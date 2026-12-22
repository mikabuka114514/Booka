package com.example.budgetapp.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * 布卡记账「检查更新」。
 *
 * 关于页的「检查更新」只在用户主动点击时联网，不做开机自检、不轮询、不自动下载安装。
 * 设置中的「自动检测更新」开关默认关闭；开启后应用启动时在后台检查新版本
 * （由 [UpdateAutoCheck] 节流为每天最多一次），发现新版本仅弹窗提示。
 * 依次尝试以下更新源，任一成功即返回：
 * 1. GitHub Releases API（经 GitHub 加速线路优先，直连兜底）；
 * 2. Releases Atom 订阅（不经 API，不受 API 限流影响）；
 * 3. 仓库根目录的 `update.json`（raw / jsDelivr 同源兜底）。
 *
 * 所有 GitHub 请求都配置了加速前缀（[GITHUB_MIRROR_PREFIXES]），
 * 国内直连 github.com / api.github.com 受限或触发限流时自动走镜像。
 */
object UpdateChecker {

    private const val TAG = "BookaUpdate"

    const val REPO = "mikabuka114514/Booka"
    const val REPO_URL = "https://github.com/$REPO"
    const val RELEASES_URL = "$REPO_URL/releases"

    const val DEVELOPER_NAME = "poorKA"
    const val DEVELOPER_HANDLE = "mikabuka114514"
    const val DEVELOPER_PROFILE_URL = "https://github.com/mikabuka114514"

    /** GitHub 加速线路：把完整 GitHub 地址拼在前缀后面即可走镜像。 */
    internal val GITHUB_MIRROR_PREFIXES = listOf(
        "https://gh-proxy.org/",
        "https://gh-proxy.com/",
    )

    private const val API_RELEASES_URL = "https://api.github.com/repos/$REPO/releases?per_page=20"
    private const val ATOM_URL = "$RELEASES_URL.atom"
    private const val UPDATE_JSON_RAW = "https://raw.githubusercontent.com/$REPO/dev/main/update.json"
    private const val UPDATE_JSON_JSDELIVR = "https://cdn.jsdelivr.net/gh/$REPO@dev/main/update.json"
    private const val GRADLE_RAW = "https://raw.githubusercontent.com/$REPO/dev/main/app/build.gradle.kts"
    private const val GRADLE_JSDELIVR = "https://cdn.jsdelivr.net/gh/$REPO@dev/main/app/build.gradle.kts"

    private const val TIMEOUT_MS = 8_000
    private const val NOTES_MAX_CHARS = 1200

    private val VERSION_RE = Regex("^[vV]?(\\d+(?:\\.\\d+){1,3}(?:-[0-9A-Za-z.]+)?)$")
    private val GRADLE_VERSION_RE = Regex("versionName\\s*=\\s*\"([^\"]+)\"")
    private val ENTRY_RE = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
    private val LINK_HREF_RE = Regex("<link[^>]*href=\"([^\"]+)\"")
    private val TAG_RE = Regex("/releases/tag/([^/?#]+)")
    private val CONTENT_RE = Regex("<content[^>]*>(.*?)</content>", RegexOption.DOT_MATCHES_ALL)
    private val HTML_TAG_RE = Regex("<[^>]+>")

    sealed interface Result {
        data class UpToDate(val currentVersion: String, val latestVersion: String) : Result
        data class UpdateAvailable(
            val currentVersion: String,
            val latestVersion: String,
            val releaseUrl: String,
            val notes: String,
            val apkUrl: String? = null,
        ) : Result
        data class Failed(val message: String) : Result
    }

    private data class ReleaseInfo(
        val version: String,
        val releaseUrl: String,
        val notes: String,
        val apkUrl: String? = null,
    )

    /**
     * 拉取最新正式版并与 [currentVersion] 比较。
     * 失败不抛异常，统一返回 [Result.Failed]，[Result.Failed.message] 可直接展示。
     */
    suspend fun check(currentVersion: String): Result = withContext(Dispatchers.IO) {
        val current = normalizeVersion(currentVersion)
        val failures = mutableListOf<String>()

        // 1. GitHub Releases API（加速线路优先，直连兜底）。
        try {
            val info = fetchReleaseFrom(GitHubSource.API)
            if (info != null) return@withContext compare(current, info)
            failures += "API：没有找到应用版本发布"
        } catch (t: Throwable) {
            Log.w(TAG, "api update check failed: ${t.message}")
            failures += "API：${t.message ?: t.javaClass.simpleName}"
        }

        // 2. Releases Atom 订阅。
        try {
            val info = fetchReleaseFrom(GitHubSource.ATOM)
            if (info != null) return@withContext compare(current, info)
            failures += "Releases：没有找到应用版本发布"
        } catch (t: Throwable) {
            Log.w(TAG, "atom update check failed: ${t.message}")
            failures += "Releases：${t.message ?: t.javaClass.simpleName}"
        }

        // 3. update.json 静态清单兜底。
        try {
            val info = fetchReleaseFrom(GitHubSource.UPDATE_JSON)
            if (info != null) return@withContext compare(current, info)
            failures += "update.json：没有版本字段"
        } catch (t: Throwable) {
            Log.w(TAG, "update.json check failed: ${t.message}")
            failures += "update.json：${t.message ?: t.javaClass.simpleName}"
        }

        // 4. 主分支 build.gradle.kts 的 versionName 兜底（仓库还没放 update.json 时也能给出结果）。
        try {
            val info = fetchReleaseFrom(GitHubSource.GRADLE)
            if (info != null) return@withContext compare(current, info)
            failures += "build.gradle.kts：没有 versionName"
        } catch (t: Throwable) {
            Log.w(TAG, "gradle version check failed: ${t.message}")
            failures += "build.gradle.kts：${t.message ?: t.javaClass.simpleName}"
        }

        Result.Failed(failures.joinToString("；"))
    }

    private enum class GitHubSource { API, ATOM, UPDATE_JSON, GRADLE }

    /** 每个更新源依次尝试加速线路 + 官方直连，首个成功解析的即返回。 */
    private fun fetchReleaseFrom(source: GitHubSource): ReleaseInfo? {
        var lastError: Throwable? = null
        for (url in candidateUrls(source)) {
            try {
                val body = fetch(url)
                val info = when (source) {
                    GitHubSource.API -> parseApiReleases(body)
                    GitHubSource.ATOM -> parseAtomReleases(body)
                    GitHubSource.UPDATE_JSON -> parseUpdateJson(body)
                    GitHubSource.GRADLE -> parseGradleVersion(body)
                }
                if (info != null) {
                    Log.i(TAG, "update check succeeded via $url")
                    return info
                }
                lastError = IllegalStateException("没有找到应用版本发布")
            } catch (t: Throwable) {
                Log.w(TAG, "update check attempt failed: $url (${t.message})")
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("没有可用的更新源")
    }

    private fun candidateUrls(source: GitHubSource): List<String> {
        val direct = when (source) {
            GitHubSource.API -> API_RELEASES_URL
            GitHubSource.ATOM -> ATOM_URL
            GitHubSource.UPDATE_JSON -> UPDATE_JSON_RAW
            GitHubSource.GRADLE -> GRADLE_RAW
        }
        val mirrored = GITHUB_MIRROR_PREFIXES.map { it + direct }
        val extra = when (source) {
            GitHubSource.UPDATE_JSON -> listOf(UPDATE_JSON_JSDELIVR)
            GitHubSource.GRADLE -> listOf(GRADLE_JSDELIVR)
            else -> emptyList()
        }
        // 加速线路优先，官方地址最后兜底。
        return mirrored + direct + extra
    }

    private fun parseApiReleases(body: String): ReleaseInfo? {
        val releases = mutableListOf<ReleaseInfo>()
        val array = JSONArray(body)
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) continue
            val tag = obj.optString("tag_name", "").trim()
            val version = versionFromTag(tag) ?: continue
            val url = obj.optString("html_url", "").trim().ifBlank { "$RELEASES_URL/tag/$tag" }
            val apkUrl = pickApkAssetUrl(obj.optJSONArray("assets"))
            releases += ReleaseInfo(version, url, obj.optString("body", "").trim(), apkUrl)
        }
        return pickLatest(releases)
    }

    /** 从 GitHub Release assets 中挑出最合适的 APK 下载直链。 */
    private fun pickApkAssetUrl(assets: JSONArray?): String? {
        if (assets == null || assets.length() == 0) return null
        var firstApk: String? = null
        var releaseApk: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim().lowercase()
            val dlUrl = asset.optString("browser_download_url", "").trim()
            if (!name.endsWith(".apk") || dlUrl.isEmpty()) continue
            if (firstApk == null) firstApk = dlUrl
            if (name.contains("release") && !name.contains("debug")) {
                releaseApk = dlUrl
            }
        }
        return releaseApk ?: firstApk
    }

    private fun parseAtomReleases(xml: String): ReleaseInfo? {
        val releases = mutableListOf<ReleaseInfo>()
        for (entry in ENTRY_RE.findAll(xml)) {
            val block = entry.groupValues[1]
            val href = LINK_HREF_RE.find(block)?.groupValues?.get(1) ?: continue
            val rawTag = TAG_RE.find(href)?.groupValues?.get(1) ?: continue
            val tag = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
            val version = versionFromTag(tag) ?: continue
            val content = CONTENT_RE.find(block)?.groupValues?.get(1).orEmpty()
            val notes = stripHtml(decodeXmlEntities(content)).trim()
            releases += ReleaseInfo(version, "https://github.com/$REPO/releases/tag/$rawTag", notes)
        }
        return pickLatest(releases)
    }

    private fun parseUpdateJson(body: String): ReleaseInfo? {
        val obj = JSONObject(body)
        val version = versionFromTag(obj.optString("version", "").trim()) ?: return null
        val url = obj.optString("url", "").trim().ifBlank { RELEASES_URL }
        val apkUrl = obj.optString("apkUrl", "").trim().takeIf { it.isNotEmpty() }
        return ReleaseInfo(version, url, obj.optString("notes", "").trim(), apkUrl)
    }

    private fun parseGradleVersion(body: String): ReleaseInfo? {
        val raw = GRADLE_VERSION_RE.find(body)?.groupValues?.get(1) ?: return null
        val version = normalizeVersion(raw)
        return ReleaseInfo(version, RELEASES_URL, "")
    }

    /** 只在正式版里挑版本号最大的；预发布后缀不主动推给用户。 */
    private fun pickLatest(releases: List<ReleaseInfo>): ReleaseInfo? =
        releases.filter { !it.version.contains('-') }
            .maxWithOrNull { a, b -> compareVersion(a.version, b.version) }

    private fun compare(current: String, info: ReleaseInfo): Result =
        if (compareVersion(info.version, current) > 0) {
            Result.UpdateAvailable(
                currentVersion = current,
                latestVersion = info.version,
                releaseUrl = info.releaseUrl,
                notes = clampNotes(info.notes),
                apkUrl = info.apkUrl,
            )
        } else {
            Result.UpToDate(current, info.version)
        }

    /** 读取应用 versionName（去掉 `-build.*` 之类的构建后缀）。 */
    fun localVersionName(context: Context): String = try {
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            ?.substringBefore('-')
            ?.trim()
            .orEmpty()
    } catch (t: Throwable) {
        Log.w(TAG, "read versionName failed: ${t.message}")
        ""
    }

    private fun normalizeVersion(version: String): String =
        version.trim().removePrefix("v").removePrefix("V").substringBefore('-').trim()

    /** 只接受 `3.9.7` / `v3.9.7` 这种版本号标签；`packs-v1` 之类的组件包标签直接忽略。 */
    internal fun versionFromTag(tag: String): String? =
        VERSION_RE.matchEntire(tag.trim())?.groupValues?.get(1)

    /**
     * 语义化版本比较：按 `.` 分段逐段比数字，缺省段视为 0。
     * 预发布后缀（`-beta`）排在同数字的正式版之前。
     */
    internal fun compareVersion(a: String, b: String): Int {
        val aCore = a.substringBefore('-').trim().removePrefix("v").removePrefix("V")
        val bCore = b.substringBefore('-').trim().removePrefix("v").removePrefix("V")
        val aParts = aCore.split('.').map { it.toIntOrNull() ?: 0 }
        val bParts = bCore.split('.').map { it.toIntOrNull() ?: 0 }
        val size = maxOf(aParts.size, bParts.size)
        for (i in 0 until size) {
            val av = aParts.getOrElse(i) { 0 }
            val bv = bParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        val aPre = a.substringAfter('-', "").trim()
        val bPre = b.substringAfter('-', "").trim()
        return when {
            aPre.isEmpty() && bPre.isEmpty() -> 0
            aPre.isEmpty() -> 1
            bPre.isEmpty() -> -1
            else -> aPre.compareTo(bPre)
        }
    }

    private fun clampNotes(notes: String): String {
        if (notes.length <= NOTES_MAX_CHARS) return notes
        return notes.take(NOTES_MAX_CHARS).trimEnd() + "…"
    }

    private fun decodeXmlEntities(text: String): String = text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    private fun stripHtml(html: String): String = html
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n")
        .replace(Regex("(?i)</li>"), "\n")
        .replace(HTML_TAG_RE, "")
        .replace(Regex("\n{3,}"), "\n\n")
        .lines()
        .joinToString("\n") { it.trim() }
        .trim()

    private fun fetch(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Booka-UpdateCheck")
            setRequestProperty("Accept", "application/json, application/atom+xml, text/plain, */*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val hint = when (code) {
                    403 -> "GitHub 访问受限（可能触发限流）"
                    404 -> "没有找到更新信息"
                    else -> "HTTP $code"
                }
                throw IllegalStateException(hint)
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}