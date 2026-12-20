package com.example.budgetapp.ai

import com.example.budgetapp.database.Transaction
import java.util.Locale

/**
 * 端侧报销单智能归集候选扫描器。
 * 扫描尚未标记已报销的支出记录，按报销高频特征词与分类识别疑似待报销项。
 */
object ReimbursementCandidateFinder {

    private val REIMBURSE_KEYWORDS = listOf(
        "出差", "报销", "发票", "高铁", "动车", "机票", "火车票", "航班",
        "酒店", "宾馆", "住宿", "打车", "滴滴", "高德打车", "曹操出行",
        "办公", "文具", "打印", "快递", "团建", "招待", "停车费", "高速费", "过路费"
    )

    private val REIMBURSE_CATEGORIES = setOf("办公", "差旅", "商务")

    data class Candidate(
        val transaction: Transaction,
        val matchedReason: String,
        val score: Int
    )

    fun findCandidates(
        transactions: List<Transaction>,
        alreadyClaimedIds: Set<Long> = emptySet()
    ): List<Candidate> {
        if (transactions.isEmpty()) return emptyList()
        val results = mutableListOf<Candidate>()
        for (tx in transactions) {
            if (tx.type != 0 || tx.amount <= 0.001) continue
            if (tx.id.toLong() in alreadyClaimedIds) continue
            if (tx.reimbursedAmount > 0.001) continue

            val text = buildString {
                if (!tx.remark.isNullOrBlank()) append(tx.remark).append(' ')
                if (!tx.note.isNullOrBlank()) append(tx.note).append(' ')
            }.lowercase(Locale.ROOT)
            val cat = tx.category?.trim().orEmpty()

            var score = 0
            val reasons = mutableListOf<String>()

            val hitKeywords = REIMBURSE_KEYWORDS.filter { text.contains(it.lowercase(Locale.ROOT)) }
            if (hitKeywords.isNotEmpty()) {
                score += 60 + (hitKeywords.size - 1) * 10
                reasons.add("命中关键词：${hitKeywords.take(2).joinToString("、")}")
            }
            if (cat in REIMBURSE_CATEGORIES) {
                score += 40
                reasons.add("分类属于「$cat」")
            }

            if (score >= 40) {
                results.add(
                    Candidate(
                        transaction = tx,
                        matchedReason = reasons.joinToString("；"),
                        score = score.coerceAtMost(100)
                    )
                )
            }
        }
        return results.sortedWith(
            compareByDescending<Candidate> { it.score }
                .thenByDescending { it.transaction.date }
        )
    }
}
