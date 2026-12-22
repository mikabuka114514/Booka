package com.example.budgetapp.util

import android.content.Context
import org.json.JSONObject

/** 本地静态版本亮点（来自 assets/release_highlights.json）。 */
data class ReleaseHighlight(
    val version: String,
    val platform: String,
    val title: String,
    val summary: String,
    val items: List<String>
)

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

    internal fun normalizeVersion(version: String): String =
        version.trim().removePrefix("v").removePrefix("V").substringBefore('-').trim()
}

/**
 * 读取本地版本亮点，并记录上次运行版本。
 * 首次安装只记录版本不弹窗；升级后首次启动返回当前版本亮点（若有），由首页弹一次窗。
 */
object ReleaseHighlightsManager {

    private const val PREFS_NAME = "release_highlights_prefs"
    private const val KEY_LAST_SEEN_VERSION = "last_seen_version"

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

    /**
     * 检查并更新上次运行版本：
     * - 无记录：首次安装，记录当前版本并返回 null；
     * - 相同或降级：不弹窗；
     * - 升级：记录当前版本并返回当前版本亮点（没有对应日志则返回 null）。
     */
    fun takePendingAfterUpgrade(context: Context, currentVersion: String): ReleaseHighlight? {
        val current = ReleaseHighlightRules.normalizeVersion(currentVersion)
        if (current.isEmpty()) return null
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = prefs.getString(KEY_LAST_SEEN_VERSION, null)
        prefs.edit().putString(KEY_LAST_SEEN_VERSION, current).apply()
        if (!ReleaseHighlightRules.shouldPromptAfterUpgrade(previous, current)) return null
        return loadCurrent(context, current)
    }
}