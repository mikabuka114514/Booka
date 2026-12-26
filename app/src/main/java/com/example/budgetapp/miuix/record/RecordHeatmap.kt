package com.example.budgetapp.miuix.record

import android.content.SharedPreferences
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 记账页日历「热力背景」与每日「支出 / 收入」双行数额的共用规则：
 * - 热力背景按所选指标（结余 / 收入 / 支出）的每日数值深浅着色，alpha 按当月最大绝对值归一化；
 * - 结余为正用收入红、为负用支出绿；收入用红、支出用绿（与记账页配色一致）；
 * - 指标优先读 record_heatmap_metric，缺失时兼容旧版 default_record_mode（0 结余 / 1 收入 / 2 支出）。
 */
internal object RecordHeatmapPrefs {
    const val KEY_ENABLED = "record_heatmap_enabled"
    const val KEY_METRIC = "record_heatmap_metric"
    const val KEY_DAY_AMOUNT_MODE = "record_day_amount_mode"
    const val METRIC_BALANCE = 0
    const val METRIC_INCOME = 1
    const val METRIC_EXPENSE = 2
    const val DAY_AMOUNT_DUAL = 0
    const val DAY_AMOUNT_BALANCE = 1

    private val labels = listOf("结余", "收入", "支出")
    private val dayAmountLabels = listOf("收入/支出", "仅结余")

    fun isEnabled(prefs: SharedPreferences): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun metric(prefs: SharedPreferences): Int {
        val legacy = prefs.getInt("default_record_mode", 0)
        val fallback = if (legacy == METRIC_INCOME || legacy == METRIC_EXPENSE) legacy else METRIC_BALANCE
        return prefs.getInt(KEY_METRIC, fallback).coerceIn(METRIC_BALANCE, METRIC_EXPENSE)
    }

    fun dayAmountMode(prefs: SharedPreferences): Int =
        prefs.getInt(KEY_DAY_AMOUNT_MODE, DAY_AMOUNT_DUAL).coerceIn(DAY_AMOUNT_DUAL, DAY_AMOUNT_BALANCE)

    fun label(metric: Int): String = labels.getOrElse(metric) { labels[METRIC_BALANCE] }

    fun dayAmountLabel(mode: Int): String = dayAmountLabels.getOrElse(mode) { dayAmountLabels[DAY_AMOUNT_DUAL] }
}

/**
 * 记账页启动/刷新时的筛选值：0 结余 / 1 收入 / 2 支出（同时作为热力图指标），3/4 为加班薪资/时长展示。
 * 旧版「记账界面默认显示」若选了加班（3/4），仍保持原来的加班展示；0/1/2 映射到热力图指标。
 */
internal fun initialRecordFilter(prefs: SharedPreferences, hideOvertime: Boolean): Int {
    val legacy = prefs.getInt("default_record_mode", 0)
    if (legacy in 3..4) {
        if (hideOvertime) return RecordHeatmapPrefs.metric(prefs)
        val overtime = prefs.getInt("overtime_display_mode", 3)
        return if (overtime in 3..4) overtime else 3
    }
    return RecordHeatmapPrefs.metric(prefs)
}

internal fun recordHeatmapValue(summary: RecordCalendarTotals?, metric: Int): Double {
    if (summary == null) return 0.0
    val value = when (metric) {
        RecordHeatmapPrefs.METRIC_INCOME -> summary.income
        RecordHeatmapPrefs.METRIC_EXPENSE -> summary.expense
        else -> summary.balance
    }
    return if (abs(value) > 0.004) value else 0.0
}

internal fun recordHeatmapMagnitude(summary: RecordCalendarTotals?, metric: Int): Double =
    abs(recordHeatmapValue(summary, metric))

internal fun recordHeatmapAlpha(magnitude: Double, maxMagnitude: Double): Float {
    if (magnitude <= 0.0 || maxMagnitude <= 0.0) return 0f
    val ratio = (magnitude / maxMagnitude).coerceIn(0.0, 1.0).toFloat()
    return 0.10f + 0.30f * sqrt(ratio)
}

internal fun formatRecordDayAmount(value: Double, prefix: Char): String {
    val text = String.format(Locale.US, "%.2f", abs(value))
    val compact = if (text.length <= 6) text else text.substringBefore('.')
    return "$prefix$compact"
}