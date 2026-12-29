package com.example.budgetapp.ai

import com.example.budgetapp.database.Transaction
import java.util.Locale
import kotlin.math.abs

/**
 * 导入/录入语义去重匹配器。
 * 在同收支类型、金额一致、时间相近的前提下，通过字符二元组相似度识别备注略有差异的疑似重复账单。
 */
object SemanticDuplicateMatcher {

    private const val DEFAULT_TIME_WINDOW_MS = 2L * 60L * 60L * 1000L // 2 小时
    private const val DEFAULT_MIN_SIMILARITY = 0.45
    const val CONFIRM_TIME_WINDOW_MS = 24L * 60L * 60L * 1000L // 确认窗检索 ±24 小时
    private const val CONFIRM_SHORT_TIME_WINDOW_MS = 30L * 60L * 1000L // 30 分钟内同额强提示

    data class Match(
        val incoming: Transaction,
        val existing: Transaction,
        val similarity: Double
    )

    data class SimilarMatch(
        val existing: Transaction,
        val similarity: Double,
        val reason: String
    )

    /** 同金额匹配：实付金额或优惠前原价任一与目标金额一致即视为同额。 */
    fun amountMatches(target: Double, paid: Double, originalAmount: Double): Boolean {
        if (abs(paid - target) <= 0.01) return true
        return originalAmount > 0.0 && abs(originalAmount - target) <= 0.01
    }

    fun findPotentialDuplicates(
        incoming: List<Transaction>,
        existing: List<Transaction>,
        timeWindowMs: Long = DEFAULT_TIME_WINDOW_MS,
        minSimilarity: Double = DEFAULT_MIN_SIMILARITY
    ): List<Match> {
        if (incoming.isEmpty() || existing.isEmpty()) return emptyList()
        val results = mutableListOf<Match>()
        for (inc in incoming) {
            val incText = cleanText(inc.remark, inc.note)
            var bestMatch: Match? = null
            for (ex in existing) {
                if (inc.type != ex.type) continue
                if (!amountMatches(inc.amount, ex.amount, ex.originalAmount)) continue
                if (abs(inc.date - ex.date) > timeWindowMs) continue
                val exText = cleanText(ex.remark, ex.note)
                val sim = bigramSimilarity(incText, exText)
                if (sim >= minSimilarity && (bestMatch == null || sim > bestMatch.similarity)) {
                    bestMatch = Match(incoming = inc, existing = ex, similarity = sim)
                }
            }
            if (bestMatch != null) results.add(bestMatch)
        }
        return results
    }

    /**
     * 面向自动记账确认弹窗的实时相似账单检测：
     * 在同收支类型、金额一致（误差 <= 0.01）、时间相近（默认 ±24 小时）的前提下，
     * 只要备注/商户相似（二元组 >= 0.45 或短词互相包含），或 30 分钟内已存在同额账单，即返回最匹配的一项。
     */
    fun findBestSimilarForConfirm(
        type: Int,
        amount: Double,
        dateMs: Long,
        note: String?,
        remark: String?,
        existing: List<Transaction>,
        timeWindowMs: Long = CONFIRM_TIME_WINDOW_MS,
        minSimilarity: Double = DEFAULT_MIN_SIMILARITY
    ): SimilarMatch? {
        if (amount <= 0.0 || existing.isEmpty()) return null
        val targetTime = if (dateMs > 0L) dateMs else System.currentTimeMillis()
        val incNote = normalizeSingle(note)
        val incRemark = normalizeSingle(remark)
        val incCandidates = listOf(incNote, incRemark).filter { it.isNotEmpty() }.distinct()
        var best: SimilarMatch? = null
        var bestDiffMs = Long.MAX_VALUE
        for (ex in existing) {
            if (!ex.isSettled) continue
            if (ex.type != type) continue
            if (!amountMatches(amount, ex.amount, ex.originalAmount)) continue
            val diffMs = abs(targetTime - ex.date)
            if (diffMs > timeWindowMs) continue

            val exCandidates = listOf(normalizeSingle(ex.note), normalizeSingle(ex.remark))
                .filter { it.isNotEmpty() }
                .distinct()
            var maxSim = 0.0
            var exactText = false
            for (ic in incCandidates) {
                for (ec in exCandidates) {
                    if (ic == ec) {
                        maxSim = 1.0
                        exactText = true
                    } else {
                        val s = bigramSimilarity(ic, ec)
                        val contains = (ic.length >= 2 && ec.length >= 2) && (ic.contains(ec) || ec.contains(ic))
                        val effective = if (contains && s < 0.72) 0.72 else s
                        if (effective > maxSim) maxSim = effective
                    }
                }
            }

            val textSimilar = maxSim >= minSimilarity
            val timeClose = diffMs <= CONFIRM_SHORT_TIME_WINDOW_MS
            if (!textSimilar && !timeClose) continue

            val reason = when {
                exactText && timeClose -> "同额同备注"
                textSimilar && timeClose -> "时间相近·商户相似"
                exactText -> "同额同备注"
                textSimilar -> "金额相同·商户相似"
                else -> "30 分钟内同额"
            }
            val better = best == null ||
                (maxSim > best.similarity + 0.05) ||
                (abs(maxSim - best.similarity) <= 0.05 && diffMs < bestDiffMs)
            if (better) {
                best = SimilarMatch(existing = ex, similarity = maxSim, reason = reason)
                bestDiffMs = diffMs
            }
        }
        return best
    }

    internal fun bigramSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) {
            return if (a.contains(b) || b.contains(a)) 1.0 else 0.0
        }
        val bgA = a.windowed(2).toSet()
        val bgB = b.windowed(2).toSet()
        val intersect = bgA.intersect(bgB).size
        return 2.0 * intersect / (bgA.size + bgB.size)
    }

    private fun cleanText(remark: String?, note: String?): String {
        val raw = remark?.takeIf { it.isNotBlank() } ?: note.orEmpty()
        return normalizeSingle(raw)
    }

    private fun normalizeSingle(raw: String?): String {
        return raw.orEmpty().trim().lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
    }
}
