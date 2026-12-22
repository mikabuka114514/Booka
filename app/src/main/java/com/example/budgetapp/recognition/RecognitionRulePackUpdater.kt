package com.example.budgetapp.recognition

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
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

    @JvmStatic
    fun readOverrideJson(context: Context): JSONObject? {
        val f = getOverrideFile(context)
        if (!f.exists() || f.length() <= 2L) return null
        return try {
            JSONObject(f.readText(Charsets.UTF_8))
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse override rule pack", t)
            null
        }
    }

    @JvmStatic
    fun clearOverride(context: Context): Boolean {
        val f = getOverrideFile(context)
        return !f.exists() || f.delete()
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
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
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
                Log.i(TAG, "Rule pack updated to v$version (${target.length()} bytes)")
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
