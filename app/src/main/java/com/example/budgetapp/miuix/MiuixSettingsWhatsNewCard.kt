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
import com.example.budgetapp.util.ReleaseHighlight
import com.example.budgetapp.util.ReleaseHighlightRules
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.UpdateChecker
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.Symbol
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.icon.symbol.Star
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import kotlin.math.cos
import kotlin.math.sin

/** 设置页顶部「新版本新功能」卡片里的一条新功能（来自 v5.1.0 及之后版本的更新日志）。 */
internal data class SettingsWhatsNewFeature(
    val text: String,
    val version: String,
    val route: MiuixSettingsRoute,
    val destinationTitle: String,
    val accent: Color
)

/** 汇总基线版本以来更新日志自动生成的一期「新版本新功能」；[id] 由版本号与新功能内容共同决定。 */
internal data class SettingsWhatsNewAnnouncement(
    val id: String,
    val version: String,
    val title: String,
    val subtitle: String,
    val features: List<SettingsWhatsNewFeature>
)

/**
 * 设置页顶部新功能卡片的内容来源与关闭状态：
 * - 内容自动汇总自 v5.1.0（[SettingsWhatsNewStore.BASELINE_VERSION]，含）到当前版本更新日志
 *   （release_highlights.json / 缓存）里的新功能条目（按「新增 / 支持」等措辞筛选并排除修复清理条目），
 *   无需在代码中手动维护功能清单；新版本发布或更新日志变化时 [SettingsWhatsNewAnnouncement.id] 自动变化；
 * - 每条新功能借助设置搜索索引 [MiuixSettingsSearchIndex] 自动匹配对应的设置子页路由，匹配不到的条目不展示；
 * - 点 ❌ 关闭后记住当次 id，同一份内容不再出现，下一次有新功能时自动重新出现。
 */
internal object SettingsWhatsNewStore {

    /** 新功能汇总基线版本：从该版本（含）开始累计后续版本的更新日志新功能。 */
    const val BASELINE_VERSION = "5.1.0"

    private const val PREFS_NAME = "settings_whats_new_prefs"
    private const val KEY_DISMISSED_ID = "dismissed_announcement_id"
    private const val MAX_FEATURES = 12
    private const val MIN_MATCH_SCORE = 12

    // 新功能判定：含「移除 / 删除 / 回滚」的修复清理条目一律不算（如「移除新增菜单里…」）；
    // 含「新增 / 上线」直接算新功能；含「支持」且没有修复、调整、重构等改进词才算新功能。
    private val strongFeatureMarkers = listOf("新增", "上线")
    private val weakFeatureMarkers = listOf("支持")
    private val hardNonFeatureMarkers = listOf("移除", "删除", "回滚")
    private val softNonFeatureMarkers = listOf("修复", "修正", "精简", "重构", "统一", "调整", "优化", "替换", "区分")

    private val accentPalette = listOf(
        Color(0xFF7B61FF),
        Color(0xFF2F7BFF),
        Color(0xFF14B8A6),
        Color(0xFF24B54B),
        Color(0xFFF97316),
        Color(0xFFEF4444)
    )

    private val titleTokenSeparators = Regex("[\\s/()（）·]+")
    private val scopePrefixSeparators = Regex("[:：]")
    // 这些词出现在设置项标题里只是品牌/平台前缀，不能单独靠标题高权重抢走其他条目的匹配。
    private val genericTitleTokens = setOf("github", "coloros", "hyperos", "android")

    /** 判断一条更新日志是否为真正的新功能（排除「移除新增菜单…」这类提到“新增”的清理修复条目）。 */
    fun isNewFeatureItem(text: String): Boolean {
        if (hardNonFeatureMarkers.any { text.contains(it) }) return false
        if (strongFeatureMarkers.any { text.contains(it) }) return true
        if (weakFeatureMarkers.any { text.contains(it) }) {
            return softNonFeatureMarkers.none { text.contains(it) }
        }
        return false
    }

    /**
     * 汇总 [BASELINE_VERSION]（含）到 [currentVersion] 之间各版本更新日志里的新功能，新版本排在前面；
     * 只保留能匹配到设置子页的新功能条目，没有可展示条目时返回 null（不展示卡片）。
     */
    fun buildAnnouncement(
        highlights: List<ReleaseHighlight>,
        currentVersion: String
    ): SettingsWhatsNewAnnouncement? {
        val version = ReleaseHighlightRules.normalizeVersion(currentVersion)
        if (version.isEmpty()) return null
        val releases = highlights
            .filter {
                val releaseVersion = it.version.trim()
                UpdateChecker.compareVersion(releaseVersion, BASELINE_VERSION) >= 0 &&
                    UpdateChecker.compareVersion(releaseVersion, version) <= 0
            }
            .sortedWith { a, b -> UpdateChecker.compareVersion(b.version.trim(), a.version.trim()) }
        val features = ArrayList<SettingsWhatsNewFeature>()
        val seenTexts = HashSet<String>()
        for (release in releases) {
            val releaseVersion = ReleaseHighlightRules.normalizeVersion(release.version)
            for (raw in release.items) {
                val text = raw.trim()
                if (text.isEmpty() || !isNewFeatureItem(text) || !seenTexts.add(text)) continue
                val destination = resolveDestination(text) ?: continue
                features += SettingsWhatsNewFeature(
                    text = text,
                    version = releaseVersion,
                    route = destination.route,
                    destinationTitle = destination.title,
                    accent = accentPalette[features.size % accentPalette.size]
                )
                if (features.size >= MAX_FEATURES) break
            }
            if (features.size >= MAX_FEATURES) break
        }
        if (features.isEmpty()) return null
        val contentHash = Integer.toHexString(
            features.joinToString("\n") { "${it.version}|${it.text}" }.hashCode()
        )
        return SettingsWhatsNewAnnouncement(
            id = "v$version-$contentHash",
            version = version,
            title = "新版本新功能",
            subtitle = "汇总 v$BASELINE_VERSION 以来可直达设置页的新功能",
            features = features
        )
    }

    fun isDismissed(context: Context, announcementId: String): Boolean =
        prefs(context).getString(KEY_DISMISSED_ID, null) == announcementId

    fun dismiss(context: Context, announcementId: String) {
        prefs(context).edit().putString(KEY_DISMISSED_ID, announcementId).apply()
    }

    private data class Destination(val route: MiuixSettingsRoute, val title: String)

    /**
     * 用设置搜索索引自动匹配该条更新日志对应的设置子页：
     * - 拆分「模块前缀：正文」后，正文命中标题/关键词权重高于前缀，避免宽泛父页前缀抢走具体子页；
     * - 跳过通用品牌/平台词（如 github/coloros/hyperos）的标题高权重，防止无关条目误跳；
     * - 同分时优先更深层的子页；得分低于阈值视为没有对应设置页，不纳入卡片展示。
     */
    private fun resolveDestination(text: String): Destination? {
        val parts = text.split(scopePrefixSeparators, limit = 2)
        val prefix = if (parts.size == 2) normalizeForMatch(parts[0]) else ""
        val body = normalizeForMatch(if (parts.size == 2) parts[1] else text)
        if (prefix.isEmpty() && body.isEmpty()) return null
        var best: Destination? = null
        var bestScore = 0
        var bestDepth = 0
        for (item in MiuixSettingsSearchIndex.items) {
            val action = item.action as? SettingsSearchAction.Route ?: continue
            var score = 0
            item.title.lowercase().split(titleTokenSeparators)
                .map { normalizeForMatch(it) }
                .filter { it.length >= 3 && it !in genericTitleTokens }
                .forEach { token ->
                    if (body.contains(token)) score += token.length * 4
                    else if (prefix.contains(token)) score += token.length * 2
                }
            item.keywords.lowercase().split(' ', '　')
                .map { normalizeForMatch(it) }
                .filter { it.length >= 2 }
                .distinct()
                .forEach { token ->
                    if (body.contains(token)) score += token.length * 2
                    else if (prefix.contains(token)) score += token.length
                }
            val depth = item.path.count { it == '›' } + 1
            if (score > bestScore || (score == bestScore && score > 0 && depth > bestDepth)) {
                bestScore = score
                bestDepth = depth
                best = Destination(action.route, item.title)
            }
        }
        return if (bestScore >= MIN_MATCH_SCORE) best else null
    }

    private fun normalizeForMatch(raw: String): String =
        raw.lowercase().replace(" ", "").replace("　", "")

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

/**
 * 设置页顶部的新版本新功能卡片：
 * - 内容自动汇总自 v5.1.0（含）到当前版本更新日志（release_highlights.json / 缓存）里的「新增」新功能；
 * - MIUIX OS4 风格的流动渐变光斑背景（系统开启「移除动画」时保持静止）；
 * - 匹配到设置子页的新功能可直接展开跳转，沿用设置树的页内展开 NavTransitions 动画；
 * - 右上角 ❌ 关闭后按「版本号 + 新功能内容」签名记住，下一次有新功能时自动重新出现。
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
    val isDark = MiuixTheme.isDark
    val isCoui = MiuixTheme.isCoui
    val couiScheme = MiuixTheme.colorScheme
    val reducedMotion = MotionPolicy.isReducedMotion(context)

    // 仅在卡片显示期间驱动背景光斑缓慢流动；系统移除动画或 COUI 主题下保持静止。
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion, isCoui) {
        if (reducedMotion || isCoui) {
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
    // COUI 独立主题：沿用卡片结构，去掉 Miuix OS4 专属的紫色流动光斑/高光带，
    // 改用 COUI 的 surface、container、primary 语义色。
    val baseColors = when {
        isCoui -> listOf(couiScheme.surface, couiScheme.surface, couiScheme.surface)
        isDark -> listOf(Color(0xFF3A1F68), Color(0xFF1E2560), Color(0xFF15112D))
        else -> listOf(Color(0xFFDCC7FF), Color(0xFFFBD3EC), Color(0xFFC9DEFF))
    }
    val titleColor = if (isCoui) couiScheme.onSurface else if (isDark) Color(0xFFF7F3FF) else Color(0xFF23193B)
    val subtitleColor = if (isCoui) couiScheme.onSurfaceVariantSummary else if (isDark) Color(0xFFC5BCE2) else Color(0xFF564A73)
    val rowBg = if (isCoui) couiScheme.surfaceContainerHigh else if (isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.62f)
    val rowBorder = if (isCoui) couiScheme.outline else if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)
    val rowTitleColor = if (isCoui) couiScheme.onSurface else if (isDark) Color(0xFFF4F0FF) else Color(0xFF2B2142)
    val chevronTint = if (isCoui) couiScheme.onSurfaceVariantSummary else if (isDark) Color(0xFFCFC6EA) else Color(0xFF7A6C99)
    val closeBg = if (isCoui) couiScheme.surfaceContainerHigh else if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.66f)
    val closeTint = if (isCoui) couiScheme.onSurfaceVariantSummary else if (isDark) Color(0xFFEDE8FB) else Color(0xFF483D62)
    val pillBg = if (isCoui) couiScheme.primary.copy(alpha = 0.14f) else if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.72f)
    val pillTint = if (isCoui) couiScheme.primary else if (isDark) Color(0xFFD9CCFF) else Color(0xFF5B3FD6)
    val transitionContainerColor = if (isCoui) couiScheme.background else if (isDark) Color(0xFF1E1936) else Color(0xFFF4E8FD)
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
                if (isCoui) {
                    drawRect(color = couiScheme.surface)
                    return@drawBehind
                }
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
            .then(
                if (isCoui) {
                    Modifier.border(0.5.dp, couiScheme.outline, shape)
                } else {
                    Modifier.border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = if (isDark) 0.32f else 0.90f),
                                Color.White.copy(alpha = if (isDark) 0.06f else 0.25f)
                            )
                        ),
                        shape = shape
                    )
                }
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
                            Symbol(
                                symbol = MiuixIcons.Symbol.Rocket,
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
                        if (announcement.version.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(pillBg)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "v${announcement.version}",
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
                    Symbol(
                        symbol = MiuixIcons.Symbol.Close,
                        contentDescription = "关闭新功能提示",
                        tint = closeTint,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // 当前版本更新日志里可直达设置页的新功能（无对应设置项的已在构建时过滤）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                announcement.features.forEach { feature ->
                    val rowShape = RoundedCornerShape(16.dp)
                    val route = feature.route
                    val rowModifier = Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .background(rowBg)
                        .border(1.dp, rowBorder, rowShape)
                        .navTransitionSource(
                            route,
                            corners = rowCorners,
                            containerColor = transitionContainerColor
                        )
                        .clickable(role = Role.Button) {
                            HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
                            MiuixSettingsFocus.request(route, "${feature.destinationTitle} ${feature.text}", feature.destinationTitle)
                            onOpenRoute(route)
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                    Row(
                        modifier = rowModifier,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(MiuixIcons.Symbol.Star, if (isCoui) couiScheme.primary else feature.accent)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = feature.text,
                                fontSize = 13.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = rowTitleColor
                            )
                            val metaText = buildString {
                                if (feature.version.isNotBlank()) append("v${feature.version}")
                                if (isNotEmpty()) append(" · ")
                                append("直达设置 · ${feature.destinationTitle}")
                            }
                            Text(
                                text = metaText,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = pillTint
                            )
                        }
                        Symbol(
                            symbol = MiuixIcons.Symbol.ChevronForward,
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
                    Symbol(
                        symbol = MiuixIcons.Symbol.ChevronForward,
                        contentDescription = null,
                        tint = pillTint,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}