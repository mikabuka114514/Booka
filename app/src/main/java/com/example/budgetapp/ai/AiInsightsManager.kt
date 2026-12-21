package com.example.budgetapp.ai

import android.content.Context
import com.example.budgetapp.miuix.stats.StatsSnapshot
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * 月度/年度/周期 AI 账单解读管理器。
 * 仅向云端发送聚合后的统计摘要（总收支、环比、Top 分类占比、日均支出），不发送单笔交易明细。
 */
object AiInsightsManager {

    private const val PREFS_NAME = "ai_insights_cache"
    private const val MAX_TOKENS = 380

    private const val SYSTEM_PROMPT = """你是 Booka 记账应用的个人财务分析助手。
请根据用户提供的本周期聚合收支统计摘要，用简体中文输出 3 到 4 条简洁、有条理的账单解读。
要求：
1. 每条单独一行，以「• 」开头，格式简洁直白，例如：
   • 收支概览：...
   • 主要支出：...
   • 趋势对比：...
   • 小建议：...
2. 不要合并成一整段长话；不要使用 Markdown 标题、表格、加粗星号或多余寒暄。
3. 不要编造输入数据里没有的数字或明细。
4. 总字数控制在 180 字以内。"""

    data class CachedInsight(
        val text: String,
        val fingerprint: String,
        val updatedAt: Long
    )

    fun buildPeriodKey(snapshot: StatsSnapshot): String {
        val date = snapshot.periodDate
        return when (snapshot.mode) {
            0 -> "year_${date.year}"
            1 -> "quarter_${date.year}_q${(date.monthValue - 1) / 3 + 1}"
            2 -> String.format(Locale.US, "month_%04d-%02d", date.year, date.monthValue)
            3 -> "week_${date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))}"
            else -> "mode${snapshot.mode}_$date"
        }
    }

    fun buildDataFingerprint(snapshot: StatsSnapshot): String {
        val sb = StringBuilder()
        sb.append(snapshot.mode).append('|')
        sb.append(snapshot.periodDate).append('|')
        sb.append(formatMoney(snapshot.totalExpense)).append('|')
        sb.append(formatMoney(snapshot.totalIncome)).append('|')
        val ov = snapshot.overview
        if (ov != null) {
            sb.append(ov.expenseMomPct?.let { String.format(Locale.US, "%.1f", it) } ?: "null").append('|')
            sb.append(ov.incomeMomPct?.let { String.format(Locale.US, "%.1f", it) } ?: "null").append('|')
        }
        snapshot.topExpenseCategories.take(5).forEach { (cat, amt) ->
            sb.append(cat).append(':').append(formatMoney(amt)).append(',')
        }
        sb.append('|')
        snapshot.topIncomeCategories.take(3).forEach { (cat, amt) ->
            sb.append(cat).append(':').append(formatMoney(amt)).append(',')
        }
        return sb.toString()
    }

    fun buildPromptPayload(snapshot: StatsSnapshot): String {
        val sb = StringBuilder()
        val scope = snapshot.scopeStr.ifBlank { snapshot.periodDate.toString() }
        sb.append("统计周期：").append(scope).append('\n')
        sb.append("总支出：¥").append(formatMoney(snapshot.totalExpense)).append('\n')
        sb.append("总收入：¥").append(formatMoney(snapshot.totalIncome)).append('\n')
        sb.append("结余：¥").append(formatMoney(snapshot.totalIncome - snapshot.totalExpense)).append('\n')
        sb.append("日均支出：¥").append(formatMoney(snapshot.dailyAvgExpense)).append('\n')

        val ov = snapshot.overview
        if (ov != null) {
            if (ov.expenseMomPct != null) {
                sb.append("支出较").append(ov.prevLabel).append("：")
                    .append(formatSignedPct(ov.expenseMomPct)).append('\n')
            }
            if (ov.incomeMomPct != null) {
                sb.append("收入较").append(ov.prevLabel).append("：")
                    .append(formatSignedPct(ov.incomeMomPct)).append('\n')
            }
        }

        if (snapshot.topExpenseCategories.isNotEmpty()) {
            sb.append("主要支出分类：")
            snapshot.topExpenseCategories.take(5).forEachIndexed { idx, (cat, amt) ->
                if (idx > 0) sb.append("、")
                val pct = if (snapshot.totalExpense > 0.001) amt / snapshot.totalExpense * 100.0 else 0.0
                sb.append(cat).append(" ¥").append(formatMoney(amt))
                    .append("(").append(String.format(Locale.US, "%.0f%%", pct)).append(")")
            }
            sb.append('\n')
        }

        if (snapshot.topIncomeCategories.isNotEmpty()) {
            sb.append("主要收入分类：")
            snapshot.topIncomeCategories.take(3).forEachIndexed { idx, (cat, amt) ->
                if (idx > 0) sb.append("、")
                sb.append(cat).append(" ¥").append(formatMoney(amt))
            }
            sb.append('\n')
        }

        if (snapshot.heatmapActiveDays > 0) {
            sb.append("本周期消费活跃天数：").append(snapshot.heatmapActiveDays).append("天\n")
        }

        return sb.toString().trim()
    }

    fun getCachedInsight(context: Context, snapshot: StatsSnapshot): CachedInsight? {
        val key = buildPeriodKey(snapshot)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(key, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) return null
            CachedInsight(
                text = text,
                fingerprint = obj.optString("fingerprint", ""),
                updatedAt = obj.optLong("updatedAt", 0L)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun isCacheFresh(cached: CachedInsight?, snapshot: StatsSnapshot): Boolean {
        if (cached == null) return false
        return cached.fingerprint == buildDataFingerprint(snapshot)
    }

    @Throws(Exception::class)
    fun generateInsight(context: Context, snapshot: StatsSnapshot, forceRefresh: Boolean = false): String {
        val cached = getCachedInsight(context, snapshot)
        if (!forceRefresh && isCacheFresh(cached, snapshot)) {
            return cached!!.text
        }
        val config = AiConfig.load(context)
        if (!config.isEnabledAndReady) {
            throw IllegalStateException("AI 记账助手未启用或未配置模型")
        }
        val client = AiAccountingClient()
        client.setConfig(config)
        val payload = AiPrivacySanitizer.sanitizeForCloudAi(buildPromptPayload(snapshot))
        val reply = client.completeTextFast(SYSTEM_PROMPT, payload, MAX_TOKENS)?.trim().orEmpty()
        if (reply.isEmpty()) {
            throw IllegalStateException("AI 未返回有效解读")
        }
        saveCachedInsight(context, buildPeriodKey(snapshot), buildDataFingerprint(snapshot), reply)
        return reply
    }

    private fun saveCachedInsight(context: Context, key: String, fingerprint: String, text: String) {
        val obj = JSONObject()
        obj.put("text", text)
        obj.put("fingerprint", fingerprint)
        obj.put("updatedAt", System.currentTimeMillis())
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, obj.toString())
            .apply()
    }

    private fun formatMoney(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun formatSignedPct(value: Double): String {
        val sign = if (value > 0) "+" else ""
        return String.format(Locale.US, "%s%.1f%%", sign, value)
    }
}
