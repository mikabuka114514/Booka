package com.example.budgetapp.ai

import com.example.budgetapp.database.Transaction
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 端侧隐形订阅 / 周期性扣款发现引擎。
 * 无需联网，通过商户分组、扣款间隔窗口与金额一致性识别尚未纳入自动续费的潜在订阅。
 */
object RecurringExpenseDetector {

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val MAX_AMOUNT_DEVIATION_RATIO = 0.20

    enum class BillingCycle(val label: String, val approxDays: Int, val minDays: Int, val maxDays: Int) {
        MONTHLY("按月", 30, 25, 35),
        QUARTERLY("按季", 90, 80, 100),
        YEARLY("按年", 365, 350, 380)
    }

    data class Candidate(
        val merchant: String,
        val category: String,
        val cycle: BillingCycle,
        val avgAmount: Double,
        val latestAmount: Double,
        val count: Int,
        val lastTimestamp: Long,
        val nextEstimatedTimestamp: Long,
        val priceIncreased: Boolean
    ) {
        val estimatedYearlyCost: Double
            get() = when (cycle) {
                BillingCycle.MONTHLY -> avgAmount * 12.0
                BillingCycle.QUARTERLY -> avgAmount * 4.0
                BillingCycle.YEARLY -> avgAmount
            }
    }

    fun detect(
        transactions: List<Transaction>,
        existingAutoRenewalNames: Set<String> = emptySet()
    ): List<Candidate> {
        if (transactions.isEmpty()) return emptyList()
        val existingNormalized = existingAutoRenewalNames
            .map { normalizeMerchant(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        val grouped = transactions
            .filter { it.type == 0 && !it.excludeFromStats && it.amount > 0.001 }
            .mapNotNull { tx ->
                val rawName = tx.remark?.takeIf { it.isNotBlank() }
                    ?: tx.note?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val key = normalizeMerchant(rawName)
                if (key.length < 2) return@mapNotNull null
                if (key in existingNormalized) return@mapNotNull null
                key to tx
            }
            .groupBy({ it.first }, { it.second })

        val results = mutableListOf<Candidate>()
        for ((merchant, list) in grouped) {
            if (list.size < 2) continue
            val sorted = list.sortedBy { it.date }
            val intervals = sorted.zipWithNext { a, b ->
                ((b.date - a.date).toDouble() / DAY_MS).roundToInt()
            }.filter { it > 0 }
            if (intervals.isEmpty()) continue

            val medianInterval = median(intervals)
            val cycle = matchCycle(medianInterval) ?: continue

            val amounts = sorted.map { it.amount }
            val avg = amounts.average()
            if (avg <= 0.001) continue
            val consistent = amounts.all { abs(it - avg) / avg <= MAX_AMOUNT_DEVIATION_RATIO }
            if (!consistent) continue

            val latest = sorted.last()
            val prevAvg = if (amounts.size >= 2) amounts.dropLast(1).average() else avg
            val priceIncreased = latest.amount > prevAvg * 1.03

            results.add(
                Candidate(
                    merchant = merchant,
                    category = latest.category?.takeIf { it.isNotBlank() } ?: "其他",
                    cycle = cycle,
                    avgAmount = avg,
                    latestAmount = latest.amount,
                    count = sorted.size,
                    lastTimestamp = latest.date,
                    nextEstimatedTimestamp = latest.date + cycle.approxDays.toLong() * DAY_MS,
                    priceIncreased = priceIncreased
                )
            )
        }
        return results.sortedByDescending { it.estimatedYearlyCost }
    }

    private fun normalizeMerchant(raw: String): String {
        return raw.trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
    }

    private fun matchCycle(intervalDays: Int): BillingCycle? {
        return BillingCycle.values().firstOrNull { intervalDays in it.minDays..it.maxDays }
    }

    private fun median(values: List<Int>): Int {
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
    }
}
