package com.example.budgetapp.ai

import com.example.budgetapp.util.CategoryRule
import java.util.Locale

/**
 * 分类规则冲突检测与冗余分析器。
 * 帮助用户发现重复关键词、停用规则以及同类型下可能产生冲突的规则。
 */
object RuleOptimizer {

    enum class IssueType {
        DUPLICATE_KEYWORD,
        OVERLAPPING_KEYWORD,
        DISABLED_RULE
    }

    data class Issue(
        val type: IssueType,
        val keyword: String,
        val detail: String,
        val involvedCount: Int
    )

    fun analyze(rules: List<CategoryRule>): List<Issue> {
        if (rules.isEmpty()) return emptyList()
        val issues = mutableListOf<Issue>()

        val disabled = rules.filter { !it.isEnabled }
        if (disabled.isNotEmpty()) {
            issues.add(
                Issue(
                    type = IssueType.DISABLED_RULE,
                    keyword = disabled.first().keyword ?: "",
                    detail = "共有 ${disabled.size} 条停用规则，可按需清理",
                    involvedCount = disabled.size
                )
            )
        }

        val enabled = rules.filter { it.isEnabled && !it.keyword.isNullOrBlank() }
        val byTypeAndKeyword = enabled.groupBy {
            "${it.type}|${it.keyword.trim().lowercase(Locale.ROOT)}"
        }
        for ((_, group) in byTypeAndKeyword) {
            if (group.size > 1) {
                val kw = group.first().keyword.trim()
                val cats = group.mapNotNull { it.category }.distinct().joinToString(" / ")
                issues.add(
                    Issue(
                        type = IssueType.DUPLICATE_KEYWORD,
                        keyword = kw,
                        detail = "存在 ${group.size} 条相同关键词规则（指向：$cats）",
                        involvedCount = group.size
                    )
                )
            }
        }

        val byType = enabled.groupBy { it.type }
        for ((_, group) in byType) {
            val unique = group.distinctBy { it.keyword.trim().lowercase(Locale.ROOT) }
            for (i in unique.indices) {
                val a = unique[i]
                val ka = a.keyword.trim().lowercase(Locale.ROOT)
                if (ka.length < 2) continue
                for (j in i + 1 until unique.size) {
                    val b = unique[j]
                    val kb = b.keyword.trim().lowercase(Locale.ROOT)
                    if (kb.length < 2 || ka == kb) continue
                    val overlaps = ka.contains(kb) || kb.contains(ka)
                    if (overlaps && a.category != b.category) {
                        issues.add(
                            Issue(
                                type = IssueType.OVERLAPPING_KEYWORD,
                                keyword = "${a.keyword} / ${b.keyword}",
                                detail = "包含冲突：「${a.keyword}」→${a.category} 与「${b.keyword}」→${b.category}",
                                involvedCount = 2
                            )
                        )
                    }
                }
            }
        }

        return issues
    }
}
