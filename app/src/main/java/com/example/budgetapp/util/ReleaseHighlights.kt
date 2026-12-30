package com.example.budgetapp.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 更新日志分段（如「新增」「优化与修复」）。 */
data class HighlightSection(
    val title: String,
    val items: List<String>
)

/** 本地静态或 GitHub Release 缓存生成的版本亮点。 */
data class ReleaseHighlight(
    val version: String,
    val platform: String,
    val title: String,
    val summary: String,
    val items: List<String>,
    val sections: List<HighlightSection> = emptyList()
) {
    /** 按分段汇总的展示数据；未显式提供 sections 时按条目语义自动归类为「新增 / 优化与修复」。 */
    fun resolvedSections(): List<HighlightSection> {
        if (sections.isNotEmpty()) return sections
        if (items.isEmpty()) return emptyList()
        val added = ArrayList<String>()
        val improved = ArrayList<String>()
        items.forEach { item ->
            if (isAddedItem(item)) added += item else improved += item
        }
        return buildList {
            if (added.isNotEmpty()) add(HighlightSection("新增", added))
            if (improved.isNotEmpty()) add(HighlightSection("优化与修复", improved))
        }
    }

    private fun isAddedItem(item: String): Boolean {
        val t = item.trim()
        val lower = t.lowercase()
        return t.startsWith("新增") || t.startsWith("添加") || lower.startsWith("feat")
                || t.contains("新增") || t.contains("支持")
    }
}

/** 升级后首次启动的版本亮点解析结果。 */
sealed interface UpgradeHighlightResult {
    data object None : UpgradeHighlightResult
    data class Available(val highlight: ReleaseHighlight) : UpgradeHighlightResult
    data class NeedsFetch(val version: String) : UpgradeHighlightResult
}

/** 纯规则：解析、匹配当前版本与判断升级后是否需要首次提示。 */
object ReleaseHighlightRules {

    const val ASSET_FILE_NAME = "release_highlights.json"

    // 仅排除明确属于仓库周边（文档/官网/许可证/发布脚本/GitHub 模板/CI）而非本软件本体的更新条目。
    private val NON_APP_SCOPE_RE = Regex(
        "^(?:readme|官网|website|license|发布|github|ci)(?:\\s*/\\s*(?:readme|官网|website|license|发布|github|ci))*\\s*[:：]",
        RegexOption.IGNORE_CASE
    )

    internal fun isAppOwnItem(item: String): Boolean {
        val trimmed = item.trim()
        if (trimmed.isEmpty()) return false
        return !NON_APP_SCOPE_RE.containsMatchIn(trimmed)
    }

    fun parse(json: String): List<ReleaseHighlight> {
        if (json.isBlank()) return emptyList()
        return try {
            val root = JSONObject(json)
            val array = root.optJSONArray("releases") ?: return emptyList()
            val result = ArrayList<ReleaseHighlight>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val version = normalizeVersion(obj.optString("version", ""))
                if (version.isEmpty()) continue
                val items = ArrayList<String>()
                val rawItems = obj.optJSONArray("items")
                if (rawItems != null) {
                    for (j in 0 until rawItems.length()) {
                        val item = rawItems.optString(j, "").trim()
                        if (isAppOwnItem(item)) items += item
                    }
                }
                val sections = ArrayList<HighlightSection>()
                val rawSections = obj.optJSONArray("sections")
                if (rawSections != null) {
                    for (s in 0 until rawSections.length()) {
                        val sec = rawSections.optJSONObject(s) ?: continue
                        val secTitle = sec.optString("title", "").trim().ifEmpty { "更新" }
                        val secItems = ArrayList<String>()
                        val arr = sec.optJSONArray("items")
                        if (arr != null) {
                            for (k in 0 until arr.length()) {
                                val it = arr.optString(k, "").trim()
                                if (isAppOwnItem(it)) secItems += it
                            }
                        }
                        if (secItems.isNotEmpty()) sections += HighlightSection(secTitle, secItems)
                    }
                }
                if (sections.isNotEmpty() && items.isEmpty()) {
                    sections.forEach { items.addAll(it.items) }
                }
                result += ReleaseHighlight(
                    version = version,
                    platform = obj.optString("platform", "all").trim().lowercase(),
                    title = obj.optString("title", "").trim(),
                    summary = obj.optString("summary", "").trim(),
                    items = items,
                    sections = sections
                )
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun findForVersion(
        releases: List<ReleaseHighlight>,
        version: String,
        platform: String = "android"
    ): ReleaseHighlight? {
        val target = normalizeVersion(version)
        if (target.isEmpty()) return null
        val normalizedPlatform = platform.trim().lowercase()
        return releases.firstOrNull { release ->
            release.version == target && (
                release.platform.isEmpty() ||
                    release.platform == "all" ||
                    release.platform == normalizedPlatform
                )
        }
    }

    /** 返回满足 previousVersion < v <= currentVersion 的所有版本（按版本号降序）。 */
    fun findSinceVersion(
        releases: List<ReleaseHighlight>,
        previousVersion: String?,
        currentVersion: String,
        platform: String = "android"
    ): List<ReleaseHighlight> {
        val current = normalizeVersion(currentVersion)
        if (current.isEmpty()) return emptyList()
        val previous = normalizeVersion(previousVersion ?: return emptyList())
        if (previous.isEmpty()) return emptyList()
        val normalizedPlatform = platform.trim().lowercase()
        return releases
            .filter { release ->
                val matchesPlatform = release.platform.isEmpty() ||
                    release.platform == "all" ||
                    release.platform == normalizedPlatform
                matchesPlatform &&
                    UpdateChecker.compareVersion(release.version, previous) > 0 &&
                    UpdateChecker.compareVersion(release.version, current) <= 0
            }
            .distinctBy { it.version }
            .sortedWith { a, b -> UpdateChecker.compareVersion(b.version, a.version) }
    }

    /** 返回 baselineVersion <= v <= currentVersion 的所有版本（含基线版本，按版本号降序）。 */
    fun findFromBaseline(
        releases: List<ReleaseHighlight>,
        baselineVersion: String,
        currentVersion: String,
        platform: String = "android"
    ): List<ReleaseHighlight> {
        val current = normalizeVersion(currentVersion)
        val baseline = normalizeVersion(baselineVersion)
        if (current.isEmpty() || baseline.isEmpty()) return emptyList()
        val normalizedPlatform = platform.trim().lowercase()
        return releases
            .filter { release ->
                val matchesPlatform = release.platform.isEmpty() ||
                    release.platform == "all" ||
                    release.platform == normalizedPlatform
                matchesPlatform &&
                    UpdateChecker.compareVersion(release.version, baseline) >= 0 &&
                    UpdateChecker.compareVersion(release.version, current) <= 0
            }
            .distinctBy { it.version }
            .sortedWith { a, b -> UpdateChecker.compareVersion(b.version, a.version) }
    }

    /** 将跨版本升级的多个版本亮点合并为一个可展示的弹窗对象（降序）。 */
    fun mergeForUpgrade(
        highlights: List<ReleaseHighlight>,
        currentVersion: String
    ): ReleaseHighlight? {
        if (highlights.isEmpty()) return null
        if (highlights.size == 1) return highlights.first()
        val current = normalizeVersion(currentVersion).ifEmpty { highlights.first().version }
        val mergedItems = ArrayList<String>()
        for (h in highlights) {
            if (h.summary.isNotBlank()) {
                mergedItems += "【v${h.version}】${h.summary}"
            }
            for (item in h.items) {
                mergedItems += "【v${h.version}】$item"
            }
        }
        return ReleaseHighlight(
            version = current,
            platform = "android",
            title = "v$current 更新日志",
            summary = "已合并自旧版本以来的 ${highlights.size} 个版本更新：",
            items = mergedItems
        )
    }

    /** 仅当当前版本确实高于上次运行版本（升级）时才提示；首次安装或降级不提示。 */
    fun shouldPromptAfterUpgrade(previousVersion: String?, currentVersion: String): Boolean {
        val current = normalizeVersion(currentVersion)
        if (current.isEmpty()) return false
        val previous = normalizeVersion(previousVersion ?: return false)
        if (previous.isEmpty()) return false
        return UpdateChecker.compareVersion(current, previous) > 0
    }

    /**
     * 把 GitHub Release 的 Markdown 更新说明转成应用内亮点条目，
     * 用于本地 release_highlights.json 没有对应版本时自动展示。
     */
    fun fromReleaseNotes(version: String, title: String, notes: String): ReleaseHighlight? {
        val normalized = normalizeVersion(version)
        if (normalized.isEmpty()) return null
        val items = notes.lineSequence()
            .mapNotNull { cleanNoteLine(it) }
            .distinct()
            .toList()
        if (items.isEmpty()) return null
        val trimmedTitle = title.trim()
        val displayTitle = if (
            trimmedTitle.isEmpty() ||
            trimmedTitle.equals("v$normalized", ignoreCase = true) ||
            trimmedTitle == normalized
        ) {
            "$normalized 版本亮点"
        } else {
            trimmedTitle
        }
        return ReleaseHighlight(
            version = normalized,
            platform = "android",
            title = displayTitle,
            summary = "",
            items = items
        )
    }

    private fun cleanNoteLine(raw: String): String? {
        var line = raw.trim()
        if (line.isEmpty()) return null
        line = line.replace(Regex("^#{1,6}\\s+"), "")
        line = line.replace(Regex("^[-*+]\\s+"), "")
        line = line.replace(Regex("^\\d+[.)]\\s+"), "")
        line = line.replace(Regex("!\\[[^]]*]\\([^)]*\\)"), "")
        line = line.replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
        line = line.replace("**", "").replace("__", "").replace("`", "")
        line = line.trim()
        if (line.isEmpty() || line == "---" || line == "*" || line == "-") return null
        if (line.startsWith("```")) return null
        if (line.startsWith("完整对比")) return null
        if (!isAppOwnItem(line)) return null
        return line
    }

    internal fun normalizeVersion(version: String): String =
        version.trim().removePrefix("v").removePrefix("V").substringBefore('-').trim()
}

/**
 * 版本亮点读写与缓存：
 * - 优先读取 assets/release_highlights.json（离线可用）；
 * - 缺失时读取上次更新弹窗或在线获取后缓存的 GitHub Release 说明；
 * - 仍缺失则标记 NeedsFetch，由界面自动向 GitHub Releases 拉取。
 */
object ReleaseHighlightsManager {

    private const val PREFS_NAME = "release_highlights_prefs"
    private const val KEY_LAST_SEEN_VERSION = "last_seen_version"
    private const val CACHE_KEY_PREFIX = "cached_highlight_"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 读取应用内置 release_highlights.json 中的全部 Android 适用版本（按版本号降序）。 */
    fun loadAll(context: Context): List<ReleaseHighlight> {
        return try {
            val json = context.applicationContext.assets
                .open(ReleaseHighlightRules.ASSET_FILE_NAME)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            ReleaseHighlightRules.parse(json)
                .filter { release ->
                    release.platform.isEmpty() ||
                        release.platform == "all" ||
                        release.platform == "android"
                }
                .distinctBy { it.version }
                .sortedWith { a, b -> UpdateChecker.compareVersion(b.version, a.version) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** 读取 previousVersion < v <= currentVersion 之间的版本亮点（降序）。 */
    fun loadSince(
        context: Context,
        previousVersion: String?,
        currentVersion: String
    ): List<ReleaseHighlight> =
        ReleaseHighlightRules.findSinceVersion(
            loadAll(context),
            previousVersion,
            currentVersion,
            platform = "android"
        )

    /**
     * 读取 baselineVersion <= v <= currentVersion 之间的版本亮点（含基线版本，降序）：
     * 以应用内置 release_highlights.json 为主，当前版本缺失内置条目时用本地缓存的 GitHub Release 说明兜底。
     */
    fun loadFromBaseline(
        context: Context,
        baselineVersion: String,
        currentVersion: String
    ): List<ReleaseHighlight> {
        val bundled = ReleaseHighlightRules.findFromBaseline(
            loadAll(context),
            baselineVersion,
            currentVersion,
            platform = "android"
        )
        val normalizedCurrent = ReleaseHighlightRules.normalizeVersion(currentVersion)
        if (bundled.any { it.version == normalizedCurrent }) return bundled
        val cached = loadCached(context, currentVersion) ?: return bundled
        return ReleaseHighlightRules.findFromBaseline(
            bundled + cached,
            baselineVersion,
            currentVersion,
            platform = "android"
        )
    }

    /** 只读取应用内置 release_highlights.json。 */
    fun loadCurrent(context: Context, version: String): ReleaseHighlight? {
        return ReleaseHighlightRules.findForVersion(
            loadAll(context),
            version,
            platform = "android"
        )
    }

    /** 优先内置文件，其次本地缓存的 GitHub Release 说明。 */
    fun loadLocalOrCached(context: Context, version: String): ReleaseHighlight? =
        loadCurrent(context, version) ?: loadCached(context, version)

    fun loadCached(context: Context, version: String): ReleaseHighlight? {
        val normalized = ReleaseHighlightRules.normalizeVersion(version)
        if (normalized.isEmpty()) return null
        val json = prefs(context).getString(CACHE_KEY_PREFIX + normalized, null) ?: return null
        return try {
            val obj = JSONObject(json)
            val items = ArrayList<String>()
            val array = obj.optJSONArray("items")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val item = array.optString(i, "").trim()
                    if (ReleaseHighlightRules.isAppOwnItem(item)) items += item
                }
            }
            ReleaseHighlight(
                version = normalized,
                platform = "android",
                title = obj.optString("title", "").trim(),
                summary = obj.optString("summary", "").trim(),
                items = items
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun cacheHighlight(context: Context, highlight: ReleaseHighlight) {
        val normalized = ReleaseHighlightRules.normalizeVersion(highlight.version)
        if (normalized.isEmpty()) return
        val obj = JSONObject()
            .put("version", normalized)
            .put("title", highlight.title)
            .put("summary", highlight.summary)
            .put("items", JSONArray(highlight.items))
        prefs(context).edit().putString(CACHE_KEY_PREFIX + normalized, obj.toString()).apply()
    }

    /** 把 GitHub Release 说明转成版本亮点并缓存；说明为空时返回 null。 */
    fun cacheFromReleaseDetails(context: Context, details: UpdateChecker.ReleaseDetails): ReleaseHighlight? {
        val highlight = ReleaseHighlightRules.fromReleaseNotes(
            details.version,
            details.title,
            details.notes
        ) ?: return null
        cacheHighlight(context, highlight)
        return highlight
    }

    /**
     * 检查并更新上次运行版本：
     * - 首次安装 / 相同 / 降级：None；
     * - 升级且本地文件或缓存有亮点：Available；
     * - 升级但本地没有：NeedsFetch，由首页异步向 GitHub Releases 获取。
     */
    fun resolveUpgradeOnLaunch(context: Context, currentVersion: String): UpgradeHighlightResult {
        val current = ReleaseHighlightRules.normalizeVersion(currentVersion)
        if (current.isEmpty()) return UpgradeHighlightResult.None
        val sharedPrefs = prefs(context)
        val previous = sharedPrefs.getString(KEY_LAST_SEEN_VERSION, null)
        sharedPrefs.edit().putString(KEY_LAST_SEEN_VERSION, current).apply()
        if (!ReleaseHighlightRules.shouldPromptAfterUpgrade(previous, current)) {
            return UpgradeHighlightResult.None
        }
        val localRange = loadSince(context, previous, current)
        val merged = if (localRange.size > 1) {
            ReleaseHighlightRules.mergeForUpgrade(localRange, current)
        } else {
            localRange.firstOrNull() ?: loadCached(context, current)
        }
        return if (merged != null) {
            UpgradeHighlightResult.Available(merged)
        } else {
            UpgradeHighlightResult.NeedsFetch(current)
        }
    }
}