package com.example.budgetapp.miuix.stats

import com.example.budgetapp.database.Transaction
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.regex.Pattern

data class StatsPieSlice(
    val label: String,
    val amount: Double,
    val isOther: Boolean = false
)

data class StatsOverview(
    val expense: Double,
    val income: Double,
    val balance: Double,
    val dailyAvg: Double,
    val prevLabel: String,
    val expenseMomPct: Double?,
    val incomeMomPct: Double?
)

data class StatsFrequentPlace(
    val name: String,
    val visits: Int,
    val totalAmount: Double,
    val avgAmount: Double
)

data class StatsTimeSlot(
    val label: String,
    val amount: Double,
    val count: Int,
    val percent: Double
)

data class StatsOvertimeSummary(
    val totalHours: Double,
    val weekdayHours: Double,
    val holidayHours: Double,
    val totalIncome: Double,
    val estimatedMonthlySalary: Double?
)

/** 按付款人/角色聚合的支出：key 为原始 payerLabel（空串代表未填写），label 为展示名。 */
data class StatsRoleSummary(
    val key: String,
    val label: String,
    val amount: Double,
    val count: Int
)

data class StatsBillSummary(
    val totalCount: Int,
    val expenseCount: Int,
    val incomeCount: Int,
    val totalExpense: Double,
    val totalIncome: Double,
    val balance: Double,
    val avgPerDay: Double,
    val largestExpense: Double,
    val largestExpenseLabel: String
)

data class StatsDimensionItem(
    val label: String,
    val amount: Double,
    val count: Int,
    val percent: Double
)

data class StatsDimensionGroup(
    val title: String,
    val items: List<StatsDimensionItem>
)

data class StatsAnnualBill(
    val year: Int,
    val expense: Double,
    val income: Double,
    val balance: Double,
    val count: Int
)

data class StatsSnapshot(
    val mode: Int,
    val periodDate: LocalDate,
    val scopeStr: String,
    val overview: StatsOverview?,
    val incomeSeries: Map<Int, Double>,
    val expenseSeries: Map<Int, Double>,
    val maxX: Int,
    val xSuffix: String,
    val customXLabels: List<String>?,
    val expensePieSlices: List<StatsPieSlice>,
    val incomePieSlices: List<StatsPieSlice>,
    val topExpenses: List<Transaction>,
    val frequentPlaces: List<StatsFrequentPlace>,
    val heatmapDailyExpenses: Map<LocalDate, Double>,
    val heatmapActiveDays: Int,
    val heatmapMaxDay: Double,
    val timeSlots: List<StatsTimeSlot>,
    val peakTimeSlotIndex: Int,
    val topExpenseCategories: List<Pair<String, Double>>,
    val totalExpense: Double,
    val dailyAvgExpense: Double,
    val topIncomeCategories: List<Pair<String, Double>>,
    val totalIncome: Double,
    val roleSummaries: List<StatsRoleSummary> = emptyList(),
    val overtime: StatsOvertimeSummary?,
    val billSummary: StatsBillSummary? = null,
    val dimensionGroups: List<StatsDimensionGroup> = emptyList()
)

object StatsAggregator {

    private class YearAcc(
        var expense: Double = 0.0,
        var income: Double = 0.0,
        var count: Int = 0
    )

    private val LEADING_TIME_PREFIX = Pattern.compile("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*")
    private val OVERTIME_HOURS_PATTERN = Pattern.compile("时长:\\s*([0-9.]+)\\s*小时")

    fun periodRangeMillis(mode: Int, periodDate: LocalDate, zone: ZoneId = ZoneId.systemDefault()): LongArray {
        val (startDate, endDate) = periodBounds(mode, periodDate)
        return longArrayOf(
            startDate.atStartOfDay(zone).toInstant().toEpochMilli(),
            endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        )
    }

    fun periodBounds(mode: Int, periodDate: LocalDate): Pair<LocalDate, LocalDate> = when (mode) {
        0 -> LocalDate.of(periodDate.year, 1, 1) to LocalDate.of(periodDate.year, 12, 31)
        1 -> periodDate.withDayOfMonth(1) to periodDate.withDayOfMonth(periodDate.lengthOfMonth())
        else -> periodDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) to
            periodDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    }

    fun aggregate(
        mode: Int,
        periodDate: LocalDate,
        transactions: List<Transaction>,
        prevTransactions: List<Transaction>?,
        hideOvertime: Boolean,
        monthlyBaseSalary: Float,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): StatsSnapshot {
        val (startDate, endDate) = periodBounds(mode, periodDate)
        val scopeStr = when (mode) {
            0 -> "本年"
            1 -> "本月"
            else -> "本周"
        }
        val prevLabel = when (mode) {
            0 -> "较去年"
            1 -> "较上月"
            else -> "较上周"
        }

        val maxX: Int
        val xSuffix: String
        val customXLabels: List<String>?
        when (mode) {
            0 -> {
                maxX = 12
                xSuffix = "月"
                customXLabels = null
            }
            1 -> {
                maxX = periodDate.lengthOfMonth()
                xSuffix = "日"
                customXLabels = null
            }
            else -> {
                maxX = 7
                xSuffix = ""
                customXLabels = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
            }
        }

        val incomeSeries = HashMap<Int, Double>()
        val expenseSeries = HashMap<Int, Double>()
        val expensePieMap = HashMap<String, Double>()
        val incomePieMap = HashMap<String, Double>()
        val roleAmounts = HashMap<String, Double>()
        val roleCounts = HashMap<String, Int>()
        val categoryCounts = HashMap<String, Int>()
        val tagAmounts = HashMap<String, Double>()
        val tagCounts = HashMap<String, Int>()
        val weekdayAmounts = HashMap<Int, Double>()
        val weekdayCounts = HashMap<Int, Int>()

        var totalExpense = 0.0
        var totalIncome = 0.0
        var expenseCount = 0
        var incomeCount = 0
        var largestExpenseAmount = 0.0
        var largestExpenseLabel = ""

        val expensesForTop = ArrayList<Transaction>()
        val placeCounts = HashMap<String, Int>()
        val placeTotals = HashMap<String, Double>()
        val dailyMap = HashMap<LocalDate, Double>()
        var maxDay = 0.0
        val slotSums = DoubleArray(4)
        val slotCounts = IntArray(4)

        var hasOvertime = false
        var totalOvertimeHours = 0.0
        var weekdayOvertimeHours = 0.0
        var holidayOvertimeHours = 0.0
        var totalOvertimeIncome = 0.0

        for (t in transactions) {
            if (!t.isSettled || t.excludeFromStats) continue
            val zdt = Instant.ofEpochMilli(t.date).atZone(zone)
            val d = zdt.toLocalDate()
            if (d.isBefore(startDate) || d.isAfter(endDate)) continue

            val index = when (mode) {
                0 -> d.monthValue
                1 -> d.dayOfMonth
                else -> d.dayOfWeek.value
            }

            if (t.type == 1) {
                incomeCount++
                if (t.category == "加班") {
                    hasOvertime = true
                    totalOvertimeIncome += t.amount
                    val note = t.note
                    if (note != null) {
                        val m = OVERTIME_HOURS_PATTERN.matcher(note)
                        if (m.find()) {
                            val hours = m.group(1)?.toDoubleOrNull() ?: 0.0
                            totalOvertimeHours += hours
                            if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) {
                                holidayOvertimeHours += hours
                            } else {
                                weekdayOvertimeHours += hours
                            }
                        }
                    }
                } else {
                    totalIncome += t.amount
                    incomeSeries[index] = (incomeSeries[index] ?: 0.0) + t.amount
                    val cat = t.category ?: "其他"
                    incomePieMap[cat] = (incomePieMap[cat] ?: 0.0) + t.amount
                }
            } else if (t.type == 0) {
                if (t.category == "资产互转") continue
                val effAmount = t.getEffectiveAmount()
                expenseCount++
                totalExpense += effAmount
                expenseSeries[index] = (expenseSeries[index] ?: 0.0) + effAmount
                val cat = t.category ?: "其他"
                expensePieMap[cat] = (expensePieMap[cat] ?: 0.0) + effAmount
                categoryCounts[cat] = (categoryCounts[cat] ?: 0) + 1
                if (effAmount > largestExpenseAmount) {
                    largestExpenseAmount = effAmount
                    largestExpenseLabel = cat
                }
                // 场景标签：按空白、逗号、# 拆分并去重
                val tagRaw = t.tags ?: ""
                if (tagRaw.isNotBlank()) {
                    tagRaw.split(Regex("[,，\\s#]+")).forEach { rawTag ->
                        val tag = rawTag.trim()
                        if (tag.isNotEmpty()) {
                            tagAmounts[tag] = (tagAmounts[tag] ?: 0.0) + effAmount
                            tagCounts[tag] = (tagCounts[tag] ?: 0) + 1
                        }
                    }
                }
                val dow = d.dayOfWeek.value
                weekdayAmounts[dow] = (weekdayAmounts[dow] ?: 0.0) + effAmount
                weekdayCounts[dow] = (weekdayCounts[dow] ?: 0) + 1
                // 按角色维度：口径与 totalExpense 完全一致（已排除不计统计/资产互转/未生效），
                // 空白付款人归入「未指定」，保证各角色金额之和等于期间支出。
                val roleKey = t.payerLabel?.trim().orEmpty()
                roleAmounts[roleKey] = (roleAmounts[roleKey] ?: 0.0) + effAmount
                roleCounts[roleKey] = (roleCounts[roleKey] ?: 0) + 1

                if (effAmount > 0) {
                    expensesForTop.add(t)

                    val place = extractMerchantName(t)
                    if (place.isNotEmpty()) {
                        placeCounts[place] = (placeCounts[place] ?: 0) + 1
                        placeTotals[place] = (placeTotals[place] ?: 0.0) + effAmount
                    }

                    val nextDaySum = (dailyMap[d] ?: 0.0) + effAmount
                    dailyMap[d] = nextDaySum
                    if (nextDaySum > maxDay) maxDay = nextDaySum

                    val hour = zdt.hour
                    val slotIdx = when {
                        hour in 5..10 -> 0
                        hour in 11..14 -> 1
                        hour in 15..21 -> 2
                        else -> 3
                    }
                    slotSums[slotIdx] += effAmount
                    slotCounts[slotIdx]++
                }
            }
        }

        val days = if (!today.isBefore(startDate) && !today.isAfter(endDate)) {
            (ChronoUnit.DAYS.between(startDate, today) + 1).coerceAtLeast(1L)
        } else {
            (ChronoUnit.DAYS.between(startDate, endDate) + 1).coerceAtLeast(1L)
        }
        val dailyAvg = totalExpense / days

        val overview = if (totalExpense <= 0.001 && totalIncome <= 0.001) {
            null
        } else {
            var expMom: Double? = null
            var incMom: Double? = null
            if (prevTransactions != null) {
                var prevExp = 0.0
                var prevInc = 0.0
                for (pt in prevTransactions) {
                    if (!pt.isSettled || pt.excludeFromStats) continue
                    if (pt.type == 0) {
                        if (pt.category == "资产互转") continue
                        prevExp += pt.getEffectiveAmount()
                    } else if (pt.type == 1 && pt.category != "加班") {
                        prevInc += pt.amount
                    }
                }
                if (prevExp > 0.01) expMom = ((totalExpense - prevExp) / prevExp) * 100.0
                if (prevInc > 0.01) incMom = ((totalIncome - prevInc) / prevInc) * 100.0
            }
            StatsOverview(
                expense = totalExpense,
                income = totalIncome,
                balance = totalIncome - totalExpense,
                dailyAvg = dailyAvg,
                prevLabel = prevLabel,
                expenseMomPct = expMom,
                incomeMomPct = incMom
            )
        }

        val expensePieSlices = buildPieSlices(expensePieMap)
        val incomePieSlices = buildPieSlices(incomePieMap)

        val topExpenses = expensesForTop.sortedByDescending { it.amount }.take(5)
        val frequentPlaces = placeCounts.keys.sortedWith(
            compareByDescending<String> { placeCounts[it] ?: 0 }
                .thenByDescending { placeTotals[it] ?: 0.0 }
        ).take(5).map { name ->
            val visits = placeCounts[name] ?: 0
            val total = placeTotals[name] ?: 0.0
            StatsFrequentPlace(
                name = name,
                visits = visits,
                totalAmount = total,
                avgAmount = if (visits > 0) total / visits else 0.0
            )
        }

        val slotNames = listOf("早晨 (05-11)", "午间 (11-15)", "晚间 (15-22)", "深夜 (22-05)")
        var peakIdx = 0
        for (i in 1..3) {
            if (slotSums[i] > slotSums[peakIdx]) peakIdx = i
        }
        val timeSlots = if (totalExpense > 0.001 && mode != 0) {
            slotNames.indices.map { i ->
                StatsTimeSlot(
                    label = slotNames[i],
                    amount = slotSums[i],
                    count = slotCounts[i],
                    percent = (slotSums[i] / totalExpense) * 100.0
                )
            }
        } else {
            emptyList()
        }

        val topExpenseCategories = expensePieMap.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key to it.value }
        val topIncomeCategories = incomePieMap.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key to it.value }

        val roleSummaries = roleAmounts.keys
            .sortedWith(
                compareByDescending<String> { roleAmounts[it] ?: 0.0 }
                    .thenBy { if (it.isEmpty()) "未指定" else it }
            )
            .map { key ->
                StatsRoleSummary(
                    key = key,
                    label = if (key.isEmpty()) "未指定" else key,
                    amount = roleAmounts[key] ?: 0.0,
                    count = roleCounts[key] ?: 0
                )
            }

        val overtime = if (!hideOvertime && hasOvertime) {
            StatsOvertimeSummary(
                totalHours = totalOvertimeHours,
                weekdayHours = weekdayOvertimeHours,
                holidayHours = holidayOvertimeHours,
                totalIncome = totalOvertimeIncome,
                estimatedMonthlySalary = if (mode == 1 && monthlyBaseSalary > 0f) {
                    monthlyBaseSalary + totalOvertimeIncome
                } else {
                    null
                }
            )
        } else {
            null
        }

        val totalIncomeAll = totalIncome + totalOvertimeIncome
        val billSummary = if (expenseCount + incomeCount > 0) {
            StatsBillSummary(
                totalCount = expenseCount + incomeCount,
                expenseCount = expenseCount,
                incomeCount = incomeCount,
                totalExpense = totalExpense,
                totalIncome = totalIncomeAll,
                balance = totalIncomeAll - totalExpense,
                avgPerDay = (expenseCount + incomeCount) / days.toDouble().coerceAtLeast(1.0),
                largestExpense = largestExpenseAmount,
                largestExpenseLabel = largestExpenseLabel
            )
        } else null

        val dimensionGroups = ArrayList<StatsDimensionGroup>()
        buildDimensionGroup("支出分类", expensePieMap, categoryCounts)?.let { dimensionGroups.add(it) }
        buildDimensionGroup(
            "付款角色",
            roleAmounts.mapKeys { (k, _) -> if (k.isEmpty()) "未指定" else k },
            roleCounts.mapKeys { (k, _) -> if (k.isEmpty()) "未指定" else k }
        )?.let { dimensionGroups.add(it) }
        buildDimensionGroup("场景标签", tagAmounts, tagCounts)?.let { dimensionGroups.add(it) }
        val weekdayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val weekdayLabeled = HashMap<String, Double>()
        val weekdayCountLabeled = HashMap<String, Int>()
        weekdayAmounts.forEach { (dow, amt) ->
            val label = weekdayNames.getOrElse(dow - 1) { "未知" }
            weekdayLabeled[label] = amt
            weekdayCountLabeled[label] = weekdayCounts[dow] ?: 0
        }
        buildDimensionGroup("消费星期", weekdayLabeled, weekdayCountLabeled)?.let { dimensionGroups.add(it) }

        return StatsSnapshot(
            mode = mode,
            periodDate = periodDate,
            scopeStr = scopeStr,
            overview = overview,
            incomeSeries = incomeSeries,
            expenseSeries = expenseSeries,
            maxX = maxX,
            xSuffix = xSuffix,
            customXLabels = customXLabels,
            expensePieSlices = expensePieSlices,
            incomePieSlices = incomePieSlices,
            topExpenses = topExpenses,
            frequentPlaces = frequentPlaces,
            heatmapDailyExpenses = dailyMap,
            heatmapActiveDays = dailyMap.size,
            heatmapMaxDay = maxDay,
            timeSlots = timeSlots,
            peakTimeSlotIndex = peakIdx,
            topExpenseCategories = topExpenseCategories,
            totalExpense = totalExpense,
            dailyAvgExpense = dailyAvg,
            topIncomeCategories = topIncomeCategories,
            totalIncome = totalIncome,
            roleSummaries = roleSummaries,
            overtime = overtime,
            billSummary = billSummary,
            dimensionGroups = dimensionGroups
        )
    }

    private fun buildDimensionGroup(
        title: String,
        amounts: Map<String, Double>,
        counts: Map<String, Int>
    ): StatsDimensionGroup? {
        val total = amounts.values.sum()
        if (total <= 0.001) return null
        val items = amounts.keys
            .sortedWith(compareByDescending<String> { amounts[it] ?: 0.0 }.thenBy { it })
            .take(5)
            .map { label ->
                val amount = amounts[label] ?: 0.0
                StatsDimensionItem(
                    label = label,
                    amount = amount,
                    count = counts[label] ?: 0,
                    percent = if (total > 0.0) amount / total * 100.0 else 0.0
                )
            }
        return if (items.isEmpty()) null else StatsDimensionGroup(title, items)
    }

    /**
     * 历年总账单聚合：仅已生效、未排除统计的收支账单（排除资产互转）。
     */
    fun aggregateAnnualBills(
        transactions: List<Transaction>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<StatsAnnualBill> {
        val map = HashMap<Int, YearAcc>()
        for (t in transactions) {
            if (!t.isSettled || t.excludeFromStats) continue
            if (t.type != 0 && t.type != 1) continue
            if (t.type == 0 && t.category == "资产互转") continue
            val year = Instant.ofEpochMilli(t.date).atZone(zone).year
            val acc = map.getOrPut(year) { YearAcc() }
            if (t.type == 1) {
                acc.income += t.amount
            } else {
                acc.expense += t.getEffectiveAmount()
            }
            acc.count++
        }
        return map.entries
            .sortedByDescending { it.key }
            .map { (year, acc) ->
                StatsAnnualBill(
                    year = year,
                    expense = acc.expense,
                    income = acc.income,
                    balance = acc.income - acc.expense,
                    count = acc.count
                )
            }
    }

    private fun buildPieSlices(pieMap: Map<String, Double>): List<StatsPieSlice> {
        if (pieMap.isEmpty()) return emptyList()
        val total = pieMap.values.sum()
        if (total <= 0.0) return emptyList()
        val threshold = total * 0.05
        var otherAmount = 0.0
        val result = ArrayList<StatsPieSlice>()
        for ((cat, amt) in pieMap) {
            if (amt >= threshold) {
                result.add(StatsPieSlice(label = cat, amount = amt, isOther = false))
            } else {
                otherAmount += amt
            }
        }
        if (otherAmount > 0.0) {
            result.add(StatsPieSlice(label = "其他", amount = otherAmount, isOther = true))
        }
        return result
    }

    private fun extractMerchantName(t: Transaction): String {
        val source = if (!t.remark.isNullOrBlank()) t.remark.trim() else t.note?.trim().orEmpty()
        // 历史账单导入把「单号 2026...」拼在备注里，商户聚合前先剥掉。
        val raw = com.example.budgetapp.util.RemarkText.stripOrderNo(source).orEmpty()
        if (raw.isEmpty()) return ""
        val cleaned = LEADING_TIME_PREFIX.matcher(raw).replaceFirst("").trim()
        if (cleaned.isEmpty() || cleaned == "平账" || cleaned == "资产互转" || cleaned == "自动续费") {
            return ""
        }
        return cleaned
    }
}
