package com.example.budgetapp.ai

import org.json.JSONObject

/**
 * 对话式查账（NL2Query）的受限只读查询意图模型与安全解析器。
 * 仅允许白名单字段，不拼接 SQL，交由本地代码在 Room / 内存集合上执行只读聚合。
 */
data class LedgerQueryIntent(
    val startDate: String? = null,
    val endDate: String? = null,
    val type: Int? = null, // 0=支出, 1=收入, null=全部
    val category: String? = null,
    val keyword: String? = null,
    val aggregate: Aggregate = Aggregate.SUM
) {
    enum class Aggregate {
        SUM,
        COUNT,
        AVG,
        TOP
    }

    companion object {
        private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun parseJson(raw: String): LedgerQueryIntent? {
            val trimmed = raw.trim()
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val body = trimmed.substring(start, end + 1)

            fun extractString(key: String): String {
                val pattern = Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"")
                return pattern.find(body)?.groupValues?.get(1)?.trim().orEmpty()
            }

            val startDate = extractString("startDate").takeIf { DATE_REGEX.matches(it) }
            val endDate = extractString("endDate").takeIf { DATE_REGEX.matches(it) }
            val type = when (extractString("type").lowercase()) {
                "expense", "0" -> 0
                "income", "1" -> 1
                else -> null
            }
            val category = extractString("category").takeIf { it.isNotEmpty() && it.length <= 32 }
            val keyword = extractString("keyword").takeIf { it.isNotEmpty() && it.length <= 32 }
            val aggregate = when (extractString("aggregate").lowercase()) {
                "count" -> Aggregate.COUNT
                "avg", "average" -> Aggregate.AVG
                "top", "max" -> Aggregate.TOP
                else -> Aggregate.SUM
            }

            return LedgerQueryIntent(
                startDate = startDate,
                endDate = endDate,
                type = type,
                category = category,
                keyword = keyword,
                aggregate = aggregate
            )
        }
    }
}
