package com.example.budgetapp.miuix.record

import com.example.budgetapp.database.RenewalItem
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

/**
 * 记账页日历使用的日期工具（农历/节日文案、续费日期匹配）。
 * 从旧 XML 日历适配器中抽出的纯函数，Compose 日历直接复用。
 */
internal object CalendarDateUtils {

    private val lunarCache = ConcurrentHashMap<LocalDate, String>()

    /** 农历/节日文案（长度超过 3 个字截断为前缀 + "..."）。 */
    fun getLunarText(date: LocalDate): String {
        lunarCache[date]?.let { return it }
        var netText = ""
        try {
            val solar = com.nlf.calendar.Solar.fromYmd(date.year, date.monthValue, date.dayOfMonth)
            val lunar = solar.lunar
            val festival = when {
                !lunar.festivals.isNullOrEmpty() -> lunar.festivals[0]
                !solar.festivals.isNullOrEmpty() -> solar.festivals[0]
                !lunar.jieQi.isNullOrEmpty() -> lunar.jieQi
                else -> ""
            }
            netText = when {
                festival.isNotEmpty() -> festival
                lunar.day == 1 -> lunar.monthInChinese + "月"
                else -> lunar.dayInChinese
            }
            if (netText.length > 3) {
                netText = netText.substring(0, 3) + "..."
            }
        } catch (_: Exception) {
        }
        lunarCache[date] = netText
        return netText
    }

    /** 判断 [targetDate] 是否命中续费项 [item] 的周期。 */
    fun isRenewalDate(item: RenewalItem, targetDate: LocalDate): Boolean {
        when (item.period) {
            "Month" -> return targetDate.dayOfMonth == item.day
            "Year" -> return targetDate.monthValue == item.month && targetDate.dayOfMonth == item.day
            "Custom" -> {
                val startYear = if (item.year > 2000) item.year else targetDate.year
                val startDate = try {
                    LocalDate.of(startYear, item.month, item.day)
                } catch (_: Exception) {
                    return false
                }
                if (targetDate.isBefore(startDate)) return false
                val value = if (item.durationValue > 0) item.durationValue else 1
                when (item.durationUnit) {
                    "Day" -> return ChronoUnit.DAYS.between(startDate, targetDate) % value == 0L
                    "Week" -> return ChronoUnit.DAYS.between(startDate, targetDate) % (7L * value) == 0L
                    "Month" -> {
                        val diffMonths = (targetDate.year - startDate.year) * 12 +
                            (targetDate.monthValue - startDate.monthValue)
                        return diffMonths >= 0 && diffMonths % value == 0 &&
                            startDate.plusMonths(diffMonths.toLong()) == targetDate
                    }
                    "Year" -> {
                        val diffYears = targetDate.year - startDate.year
                        return diffYears >= 0 && diffYears % value == 0 &&
                            startDate.plusYears(diffYears.toLong()) == targetDate
                    }
                }
            }
        }
        return false
    }
}