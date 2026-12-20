package com.example.budgetapp.ai

import android.content.Context

/**
 * AI 赋能能力中心开关配置与元数据注册表。
 * 统一管理 7 项 AI 能力的独立开关（默认开启），并明确标注数据边界（纯端侧 / 聚合摘要 / 本地解析）。
 */
object AiFeatureFlags {

    private const val PREFS_NAME = "ai_feature_flags"

    enum class Feature(
        val key: String,
        val title: String,
        val description: String,
        val privacyTag: String,
        val entryHint: String
    ) {
        STATS_INSIGHT(
            key = "ai_stats_insight",
            title = "AI 账单解读",
            description = "基于本周期总收支、环比与分类占比生成 3–4 句解读",
            privacyTag = "仅聚合摘要",
            entryHint = "统计页"
        ),
        BUDGET_ADVISOR(
            key = "ai_budget_advisor",
            title = "AI 预算建议",
            description = "评估本月预算执行进度，给出日均控制与调整建议",
            privacyTag = "仅聚合摘要",
            entryHint = "预算页"
        ),
        RECURRING_DETECTOR(
            key = "ai_recurring_detector",
            title = "隐形订阅发现",
            description = "自动识别按月/季/年周期性扣款与涨价项目",
            privacyTag = "纯端侧离线",
            entryHint = "统计页"
        ),
        REIMBURSEMENT_FINDER(
            key = "ai_reimbursement_finder",
            title = "报销单智能归集",
            description = "扫描未报销的差旅、打车、办公等疑似待报销消费",
            privacyTag = "纯端侧离线",
            entryHint = "报销单页"
        ),
        RULE_OPTIMIZER(
            key = "ai_rule_optimizer",
            title = "规则体检与冲突检测",
            description = "检测重复关键词、包含冲突与长期停用的冗余规则",
            privacyTag = "纯端侧离线",
            entryHint = "分类规则页"
        ),
        SEMANTIC_DEDUP(
            key = "ai_semantic_dedup",
            title = "导入语义去重",
            description = "导入预演时识别金额相同、时间相近且商户相似的记录",
            privacyTag = "纯端侧离线",
            entryHint = "导入预演弹窗"
        ),
        LEDGER_QUERY_INTENT(
            key = "ai_ledger_query_intent",
            title = "对话式查账条件识别",
            description = "在 AI 聊天回复中安全提取只读查账筛选条件",
            privacyTag = "本地解析",
            entryHint = "AI 聊天页"
        ),
        AI_ACCOUNTING_ASSISTANT(
            key = "ai_accounting_assistant",
            title = "AI 记账助手",
            description = "文本 / 截图 / 语音识账与 AI 查账聊天",
            privacyTag = "模型调用",
            entryHint = "AI 设置"
        ),
        AUTOTRACK_AI_REFINER(
            key = "ai_autotrack_refiner",
            title = "自动记账 AI 精炼",
            description = "无障碍自动记账文本解析与分类精炼",
            privacyTag = "模型调用",
            entryHint = "自动记账设置"
        ),
        IMPORT_AI_PROOFREAD(
            key = "ai_import_proofread",
            title = "导入 AI 批量校对",
            description = "导入第三方账单时批量校对分类",
            privacyTag = "模型调用",
            entryHint = "导入预演弹窗"
        ),
        AA_AI_CATEGORY(
            key = "ai_aa_category",
            title = "AA 分摊 AI 分类",
            description = "AA 分摊记录自动匹配消费分类",
            privacyTag = "模型调用",
            entryHint = "AA 分摊"
        ),
        XIAOAI_AI_CATEGORY(
            key = "ai_xiaoai_category",
            title = "小爱记账 AI 对齐",
            description = "小爱记账自定义分类语义对齐",
            privacyTag = "模型调用",
            entryHint = "小爱记账设置"
        )
    }

    fun isEnabled(context: Context, feature: Feature): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(feature.key, true)
    }

    fun setEnabled(context: Context, feature: Feature, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(feature.key, enabled)
            .apply()
    }

    fun resetAll(context: Context) {
        val editor = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
        Feature.values().forEach { editor.putBoolean(it.key, true) }
        editor.apply()
    }
}
