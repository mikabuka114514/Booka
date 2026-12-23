package com.example.budgetapp.recognition

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.budgetapp.a11y.A11yRuleRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.LinkedHashSet
import java.util.concurrent.Executors

/**
 * 识别规则包（轻 JSON）按需热更新管理器。
 *
 * - 覆盖包仅保存在 filesDir/rules/recognition_rules_override.json，作为内置规则的补充/兜底；
 * - 绝不修改或覆盖用户的 AiCategoryRuleManager 自定义规则与 MerchantCategoryMemory 商户记忆；
 * - 先下载到临时文件并校验为合法 JSON 对象后再原子替换；删除即可立即恢复纯内置规则。
 */
object RecognitionRulePackUpdater {

    private const val TAG = "RulePackUpdater"
    private const val DIR_NAME = "rules"
    private const val FILE_NAME = "recognition_rules_override.json"
    private const val TMP_SUFFIX = ".tmp"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    interface Callback {
        fun onSuccess(version: Int, file: File)
        fun onError(message: String)
    }

    @JvmStatic
    fun getOverrideFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return File(dir, FILE_NAME)
    }

    @JvmStatic
    fun hasOverride(context: Context): Boolean {
        val f = getOverrideFile(context)
        return f.exists() && f.length() > 2L
    }

    /** 剥离可能存在的前导 UTF-8 BOM（\uFEFF），防止 Android org.json 解析远端文件失败。 */
    @JvmStatic
    fun stripBom(text: String): String {
        return if (text.startsWith('\uFEFF')) text.substring(1) else text
    }

    @JvmStatic
    fun readOverrideJson(context: Context): JSONObject? {
        val f = getOverrideFile(context)
        if (!f.exists() || f.length() <= 2L) return null
        return try {
            val raw = stripBom(f.readText(Charsets.UTF_8)).trim()
            if (raw.isEmpty()) null else JSONObject(raw)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse override rule pack", t)
            null
        }
    }

    /** 读取本地已保存的远端覆盖包并应用到词表与内置无障碍规则（不覆盖用户自定义规则与开关）。 */
    @JvmStatic
    fun applySavedOverride(context: Context) {
        val json = readOverrideJson(context) ?: return
        applyOverrideToRulePack(json)
        A11yRuleRepository.applyBuiltInOverlayFromJson(context, json)
    }

    @JvmStatic
    fun applyOverrideToRulePack(json: JSONObject) {
        val strongSuccess = readStringSet(json.optJSONArray("strongSuccessPhrases"))
        val refund = readStringSet(json.optJSONArray("refundPhrases"))
        if (strongSuccess.isNotEmpty() || refund.isNotEmpty()) {
            RecognitionRulePack.setRemotePhraseOverrides(strongSuccess, refund)
        }
    }

    private fun readStringSet(arr: JSONArray?): Set<String> {
        if (arr == null || arr.length() == 0) return emptySet()
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val item = arr.optString(i, "").trim()
            if (item.isNotEmpty()) out.add(item)
        }
        return out
    }

    @JvmStatic
    fun clearOverride(context: Context): Boolean {
        val remoteIds = readOverlayRuleIds(readOverrideJson(context))
        RecognitionRulePack.clearRemotePhraseOverrides()
        A11yRuleRepository.restoreBuiltInsToDefaults(context, remoteIds)
        val f = getOverrideFile(context)
        return !f.exists() || f.delete()
    }

    private fun readOverlayRuleIds(json: JSONObject?): Set<String> {
        val arr = json?.optJSONArray("a11yRules") ?: return emptySet()
        val ids = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val id = arr.optJSONObject(i)?.optString("id", "")?.trim().orEmpty()
            if (id.isNotEmpty()) ids.add(id)
        }
        return ids
    }

    @JvmStatic
    fun fetchAndSaveAsync(context: Context, url: String, callback: Callback) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            callback.onError("规则包地址为空")
            return
        }
        val appCtx = context.applicationContext
        executor.execute {
            val target = getOverrideFile(appCtx)
            val tmp = File(target.parentFile, FILE_NAME + TMP_SUFFIX)
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    postError(callback, "拉取规则包失败（HTTP $code）")
                    return@execute
                }
                val body = stripBom(
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                ).trim()
                val json = JSONObject(body)
                val version = json.optInt("version", 0)
                FileOutputStream(tmp).use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    postError(callback, "保存规则包失败")
                    return@execute
                }
                applyOverrideToRulePack(json)
                val updatedA11yCount = A11yRuleRepository.applyBuiltInOverlayFromJson(appCtx, json)
                Log.i(TAG, "Rule pack updated to v$version (${target.length()} bytes, a11yOverlay=$updatedA11yCount)")
                mainHandler.post { callback.onSuccess(version, target) }
            } catch (t: Throwable) {
                tmp.delete()
                Log.w(TAG, "Rule pack update failed", t)
                postError(callback, t.message ?: t.javaClass.simpleName)
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun postError(callback: Callback, message: String) {
        mainHandler.post { callback.onError(message) }
    }
}
