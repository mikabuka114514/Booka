package com.example.budgetapp.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 本地静态或 GitHub Release 缓存生成的版本亮点。 */
data class ReleaseHighlight(
    val version: String,
    val platform: String,
    val title: String,
    val summary: String,
    val items: List<String>
)

/** 升级后首次启动的版本亮点解析结果。 */
sealed interface UpgradeHighlightResult {
    data object None : UpgradeHighlightResult
    data class Available(val highlight: ReleaseHighlight) : UpgradeHighlightResult
    data class NeedsFetch(val version: String) : UpgradeHighlightResult
}

/** 纯规则：解析、匹配当前版本与判断升级后是否需要首次提示。 */
object ReleaseHighlightRules {

    const val ASSET_FILE_NAME = "release_highlights.json"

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
                        if (item.isNotEmpty()) items += item
                    }
                }
                result += ReleaseHighlight(
                    version = version,
                    platform = obj.optString("platform", "all").trim().lowercase(),
                    title = obj.optString("title", "").trim(),
                    summary = obj.optString("summary", "").trim(),
                    items = items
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
            .take(12)
            .map { line -> if (line.length > 160) line.take(160).trimEnd() + "…" else line }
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

    /** 只读取应用内置 release_highlights.json。 */
    fun loadCurrent(context: Context, version: String): ReleaseHighlight? {
        return try {
            val json = context.applicationContext.assets
                .open(ReleaseHighlightRules.ASSET_FILE_NAME)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            ReleaseHighlightRules.findForVersion(
                ReleaseHighlightRules.parse(json),
                version,
                platform = "android"
            )
        } catch (_: Throwable) {
            null
        }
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
                    if (item.isNotEmpty()) items += item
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
        val local = loadLocalOrCached(context, current)
        return if (local != null) {
            UpgradeHighlightResult.Available(local)
        } else {
            UpgradeHighlightResult.NeedsFetch(current)
        }
    }
}