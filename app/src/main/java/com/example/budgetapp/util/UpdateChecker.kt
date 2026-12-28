package com.example.budgetapp.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * 布卡记账「检查更新」。
 *
 * 关于页的「检查更新」只在用户主动点击时联网，不做开机自检、不轮询、不自动下载安装。
 * 设置中的「自动检测更新」开关默认关闭；开启后每次打开应用或回到前台时在后台检查新版本，
 * 发现新版本仅弹窗提示。
 * 依次尝试以下两个 GitHub 官方来源，任一成功即返回：
 * 1. GitHub Releases API（经 GitHub 加速线路优先，直连兜底）；
 * 2. Releases Atom 订阅（不经 API，不受 API 限流影响）。
 *
 * 版本号完全以 GitHub Releases 中的正式发布为准，不再读取仓库里的静态 update.json 或 build.gradle.kts，
 * 避免静态文件过期导致误判「已是最新」或把未发布的开发版本当成正式更新。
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

    private const val TIMEOUT_MS = 8_000
    /** 成功结果缓存有效期：自动检查、版本亮点拉取与手动检查在短时间内共享同一次网络结果。 */
    private const val RELEASES_CACHE_TTL_MS = 60_000L
    /** 全部更新源失败后的冷却时间，避免并发调用反复重跑「2 镜像 + 直连 × API/ATOM」6 个地址。 */
    private const val FAILURE_BACKOFF_MS = 15_000L

    private val VERSION_RE = Regex("^[vV]?(\\d+(?:\\.\\d+){1,3}(?:-[0-9A-Za-z.]+)?)$")
    private val ENTRY_RE = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
    private val ENTRY_TITLE_RE = Regex("<title[^>]*>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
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

    /** 指定版本的 GitHub Release 说明（用于自动展示版本亮点）。 */
    data class ReleaseDetails(
        val version: String,
        val title: String,
        val notes: String,
        val releaseUrl: String,
    )

    private data class ReleaseInfo(
        val version: String,
        val releaseUrl: String,
        val notes: String,
        val apkUrl: String? = null,
        val title: String = "",
    )

    private data class ReleasesCache(
        val releases: List<ReleaseInfo>,
        val fetchedAtMs: Long,
    )

    /** 单飞锁：自动检查、版本亮点拉取与手动检查并发触发时，只允许一轮网络请求在跑。 */
    private val releasesLock = Mutex()

    @Volatile
    private var releasesCache: ReleasesCache? = null

    @Volatile
    private var lastFailureAtMs: Long = 0L

    @Volatile
    private var lastFailureDetail: String = ""

    /**
     * 拉取最新正式版并与 [currentVersion] 比较。
     * 失败不抛异常，统一返回 [Result.Failed]，[Result.Failed.message] 可直接展示。
     * 默认复用 60 秒内的成功缓存 / 15 秒内的失败冷却；用户手动点「检查更新」时传 [force] = true 穿透。
     */
    suspend fun check(currentVersion: String, force: Boolean = false): Result = withContext(Dispatchers.IO) {
        val current = normalizeVersion(currentVersion)
        val result = try {
            val releases = fetchReleasesWithCache(force)
            val info = pickLatest(releases)
            if (info != null) compare(current, info) else Result.Failed("没有找到应用版本发布")
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.Failed(t.message ?: t.javaClass.simpleName)
        }
        when (result) {
            is Result.UpdateAvailable -> Log.i(TAG, "check result: update available current=$current latest=${result.latestVersion}")
            is Result.UpToDate -> Log.i(TAG, "check result: up to date current=$current latest=${result.latestVersion}")
            is Result.Failed -> Log.w(TAG, "check result: failed current=$current ($result.message)")
        }
        result
    }

    /**
     * 按版本号从 GitHub Releases 获取对应版本的说明，供「版本更新」页与升级亮点缓存使用。
     * 本地内置日志缺失时作为自动兜底；拿不到时返回 null，不抛异常。
     */
    suspend fun fetchReleaseDetails(version: String): ReleaseDetails? = withContext(Dispatchers.IO) {
        val target = normalizeVersion(version)
        if (target.isEmpty()) return@withContext null
        try {
            val info = fetchReleasesWithCache()
                .firstOrNull { !it.version.contains('-') && it.version == target }
                ?: return@withContext null
            ReleaseDetails(
                version = target,
                title = info.title,
                notes = info.notes,
                releaseUrl = info.releaseUrl
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "fetch release details failed via API/ATOM: ${t.message}")
            null
        }
    }

    private enum class GitHubSource { API, ATOM }

    /**
     * 依次尝试 GitHub Releases API 与 Releases Atom 订阅（每个源内部按加速线路 → 官方直连）。
     * 结果带 60 秒成功缓存与 15 秒失败冷却，并发调用在 [releasesLock] 上排队并复用同一轮结果，
     * 避免上一次失败触发的多入口重复请求风暴（6 个地址 × 每次调用）。
     */
    private suspend fun fetchReleasesWithCache(force: Boolean = false): List<ReleaseInfo> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = releasesCache
            if (!force && cached != null && now - cached.fetchedAtMs in 0 until RELEASES_CACHE_TTL_MS) {
                return@withContext cached.releases
            }
            releasesLock.withLock {
                val lockedNow = System.currentTimeMillis()
                val lockedCache = releasesCache
                if (!force && lockedCache != null && lockedNow - lockedCache.fetchedAtMs in 0 until RELEASES_CACHE_TTL_MS) {
                    return@withLock lockedCache.releases
                }
                if (!force && lastFailureAtMs > 0L && lockedNow - lastFailureAtMs in 0 until FAILURE_BACKOFF_MS) {
                    throw IllegalStateException(lastFailureDetail.ifBlank { "刚刚检查更新失败，请稍后再试" })
                }
                val failures = mutableListOf<String>()
                for (source in GitHubSource.values()) {
                    val label = if (source == GitHubSource.API) "API" else "Releases"
                    try {
                        val releases = fetchReleasesFrom(source)
                        if (releases.isNotEmpty()) {
                            releasesCache = ReleasesCache(releases, System.currentTimeMillis())
                            lastFailureAtMs = 0L
                            lastFailureDetail = ""
                            return@withLock releases
                        }
                        failures += "$label：没有找到应用版本发布"
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Log.w(TAG, "${source.name.lowercase()} update check failed: ${t.message}")
                        failures += "$label：${t.message ?: t.javaClass.simpleName}"
                    }
                }
                val detail = failures.joinToString("；")
                lastFailureAtMs = System.currentTimeMillis()
                lastFailureDetail = detail
                throw IllegalStateException(detail)
            }
        }

    private fun fetchReleasesFrom(source: GitHubSource): List<ReleaseInfo> {
        var lastError: Throwable? = null
        for (url in candidateUrls(source)) {
            try {
                val body = fetch(url)
                val releases = when (source) {
                    GitHubSource.API -> parseApiReleases(body)
                    GitHubSource.ATOM -> parseAtomReleases(body)
                }
                if (releases.isNotEmpty()) {
                    Log.i(TAG, "update check succeeded via $url")
                    return releases
                }
                lastError = IllegalStateException("没有找到应用版本发布")
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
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
        }
        val mirrored = GITHUB_MIRROR_PREFIXES.map { it + direct }
        // 加速线路优先，官方 GitHub 地址最后兜底。
        return mirrored + direct
    }

    private fun parseApiReleases(body: String): List<ReleaseInfo> {
        val releases = mutableListOf<ReleaseInfo>()
        val array = JSONArray(body)
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) continue
            val tag = obj.optString("tag_name", "").trim()
            val version = versionFromTag(tag) ?: continue
            val url = obj.optString("html_url", "").trim().ifBlank { "$RELEASES_URL/tag/$tag" }
            if (!isAllowedReleaseUrl(url)) continue
            val apkUrl = pickApkAssetUrl(obj.optJSONArray("assets"))
            releases += ReleaseInfo(
                version = version,
                releaseUrl = url,
                notes = obj.optString("body", "").trim(),
                apkUrl = apkUrl,
                title = obj.optString("name", "").trim()
            )
        }
        return releases
    }

    /** 仅放行官方仓库 Releases 页面地址，防止镜像或异常响应混入其他项目/来源条目。 */
    internal fun isAllowedReleaseUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://github.com/$REPO/releases/tag/") ||
            trimmed.startsWith("/$REPO/releases/tag/")
    }

    /** 仅放行官方仓库 Releases 下载地址，防止第三方镜像伪造跨包名木马直链。 */
    internal fun isAllowedApkDownloadUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://github.com/$REPO/releases/download/") ||
            trimmed.startsWith("https://objects.githubusercontent.com/")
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
            if (!name.endsWith(".apk") || dlUrl.isEmpty() || !isAllowedApkDownloadUrl(dlUrl)) continue
            if (firstApk == null) firstApk = dlUrl
            if (name.contains("release") && !name.contains("debug")) {
                releaseApk = dlUrl
            }
        }
        return releaseApk ?: firstApk
    }

    private fun parseAtomReleases(xml: String): List<ReleaseInfo> {
        val releases = mutableListOf<ReleaseInfo>()
        for (entry in ENTRY_RE.findAll(xml)) {
            val block = entry.groupValues[1]
            val href = LINK_HREF_RE.find(block)?.groupValues?.get(1) ?: continue
            if (!isAllowedReleaseUrl(href)) continue
            val rawTag = TAG_RE.find(href)?.groupValues?.get(1) ?: continue
            val tag = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
            val version = versionFromTag(tag) ?: continue
            val content = CONTENT_RE.find(block)?.groupValues?.get(1).orEmpty()
            val notes = stripHtml(decodeXmlEntities(content)).trim()
            val rawTitle = ENTRY_TITLE_RE.find(block)?.groupValues?.get(1).orEmpty()
            val title = stripHtml(decodeXmlEntities(rawTitle)).trim()
            releases += ReleaseInfo(
                version = version,
                releaseUrl = "https://github.com/$REPO/releases/tag/$rawTag",
                notes = notes,
                title = title
            )
        }
        return releases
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
                notes = info.notes,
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