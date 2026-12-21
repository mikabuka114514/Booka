package com.example.budgetapp.ai

import android.content.Context
import com.example.budgetapp.miuix.budget.BudgetHeaderSummary
import com.example.budgetapp.miuix.budget.CategoryBudgetItem
import org.json.JSONObject
import java.util.Locale

/**
 * 智能预算建议管理器。
 * 仅向云端发送当前月度预算总额、已支出与分类预算摘要，不发送单笔交易明细。
 */
object AiBudgetAdvisor {

    private const val PREFS_NAME = "ai_budget_advisor_cache"
    private const val MAX_TOKENS = 380

    private const val SYSTEM_PROMPT = """你是 Booka 记账应用的预算规划助手。
请根据用户提供的本月预算执行情况与分类支出摘要，用简体中文输出 3 到 4 条简洁、有条理的预算建议。
要求：
1. 每条单独一行，以「• 」开头，格式简洁直白，例如：
   • 执行情况：...
   • 剩余目标：...
   • 超支提醒：...
   • 调整建议：...
2. 不要合并成一整段长话；不要使用 Markdown 标题、表格、加粗星号或多余寒暄。
3. 不要编造输入数据里没有的数字。
4. 总字数控制在 160 字以内。"""

    data class CachedAdvice(
        val text: String,
        val fingerprint: String,
        val updatedAt: Long
    )

    fun buildDataFingerprint(
        periodKey: String,
        summary: BudgetHeaderSummary,
        categoryItems: List<CategoryBudgetItem>
    ): String {
        val sb = StringBuilder()
        sb.append(periodKey).append('|')
        sb.append(formatMoney(summary.monthlyBudget)).append('|')
        sb.append(formatMoney(summary.actualExpense)).append('|')
        categoryItems.sortedBy { it.name }.take(8).forEach { item ->
            sb.append(item.name).append(':')
                .append(formatMoney(item.limit.toDouble())).append('/')
                .append(formatMoney(item.spent)).append(',')
        }
        return sb.toString()
    }

    fun buildPromptPayload(
        periodKey: String,
        summary: BudgetHeaderSummary,
        categoryItems: List<CategoryBudgetItem>
    ): String {
        val sb = StringBuilder()
        sb.append("预算月份：").append(periodKey).append('\n')
        if (summary.hasBudget) {
            sb.append("本月总预算：¥").append(formatMoney(summary.monthlyBudget)).append('\n')
            sb.append("已支出：¥").append(formatMoney(summary.actualExpense)).append('\n')
            sb.append("剩余可用：¥").append(formatMoney(summary.monthRemaining)).append('\n')
            sb.append("当前日均可用：¥").append(formatMoney(summary.dailyAvailable)).append('\n')
        } else {
            sb.append("当前尚未设置月度总预算，本月已支出：¥").append(formatMoney(summary.actualExpense)).append('\n')
        }
        if (categoryItems.isNotEmpty()) {
            sb.append("分类预算执行：\n")
            categoryItems.sortedByDescending {
                if (it.limit > 0f) it.spent / it.limit else 0.0
            }.take(8).forEach { item ->
                val pct = if (item.limit > 0f) item.spent / item.limit * 100.0 else 0.0
                sb.append("- ").append(item.name)
                    .append("：已花 ¥").append(formatMoney(item.spent))
                    .append(" / 预算 ¥").append(formatMoney(item.limit.toDouble()))
                    .append("（").append(String.format(Locale.US, "%.0f%%", pct)).append("）\n")
            }
        }
        return sb.toString().trim()
    }

    fun getCachedAdvice(context: Context, periodKey: String): CachedAdvice? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(periodKey, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) return null
            CachedAdvice(
                text = text,
                fingerprint = obj.optString("fingerprint", ""),
                updatedAt = obj.optLong("updatedAt", 0L)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun isCacheFresh(
        cached: CachedAdvice?,
        periodKey: String,
        summary: BudgetHeaderSummary,
        categoryItems: List<CategoryBudgetItem>
    ): Boolean {
        if (cached == null) return false
        return cached.fingerprint == buildDataFingerprint(periodKey, summary, categoryItems)
    }

    @Throws(Exception::class)
    fun generateAdvice(
        context: Context,
        periodKey: String,
        summary: BudgetHeaderSummary,
        categoryItems: List<CategoryBudgetItem>,
        forceRefresh: Boolean = false
    ): String {
        val cached = getCachedAdvice(context, periodKey)
        if (!forceRefresh && isCacheFresh(cached, periodKey, summary, categoryItems)) {
            return cached!!.text
        }
        val config = AiConfig.load(context)
        if (!config.isEnabledAndReady) {
            throw IllegalStateException("AI 记账助手未启用或未配置模型")
        }
        val client = AiAccountingClient()
        client.setConfig(config)
        val payload = AiPrivacySanitizer.sanitizeForCloudAi(
            buildPromptPayload(periodKey, summary, categoryItems)
        )
        val reply = client.completeTextFast(SYSTEM_PROMPT, payload, MAX_TOKENS)?.trim().orEmpty()
        if (reply.isEmpty()) {
            throw IllegalStateException("AI 未返回有效建议")
        }
        saveCachedAdvice(
            context,
            periodKey,
            buildDataFingerprint(periodKey, summary, categoryItems),
            reply
        )
        return reply
    }

    private fun saveCachedAdvice(context: Context, key: String, fingerprint: String, text: String) {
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
}
