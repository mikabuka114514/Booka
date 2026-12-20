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

    data class Match(
        val incoming: Transaction,
        val existing: Transaction,
        val similarity: Double
    )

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
                if (abs(inc.amount - ex.amount) > 0.01) continue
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
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
    }
}
