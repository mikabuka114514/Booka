package com.example.budgetapp.miuix.stats

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StatsAggregatorTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun ts(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun tx(
        id: Int,
        date: LocalDate,
        hour: Int,
        type: Int,
        category: String,
        amount: Double,
        note: String = "",
        remark: String = ""
    ): Transaction = Transaction(ts(date, hour), type, category, amount, note, remark).apply {
        this.id = id
    }

    @Test
    fun `aggregate excludes transfers and overtime from normal income and merges small pie slices`() {
        val period = LocalDate.of(2026, 4, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 1), 9, 0, "餐饮", 960.0, remark = "04-01 09:00 麦当劳"),
            tx(2, LocalDate.of(2026, 4, 2), 13, 0, "零食", 40.0, remark = "04-02 13:00 麦当劳"),
            tx(3, LocalDate.of(2026, 4, 3), 18, 2, "资产互转", 500.0, note = "微信 -> 支付宝"),
            tx(4, LocalDate.of(2026, 4, 4), 20, 1, "工资", 8000.0),
            tx(5, LocalDate.of(2026, 4, 5), 21, 1, "加班", 300.0, note = "时长: 3.0 小时")
        )
        val prevTxs = listOf(
            tx(10, LocalDate.of(2026, 3, 10), 12, 0, "餐饮", 500.0)
        )

        val snap = StatsAggregator.aggregate(
            mode = 1,
            periodDate = period,
            transactions = txs,
            prevTransactions = prevTxs,
            hideOvertime = false,
            monthlyBaseSalary = 5000f,
            today = LocalDate.of(2026, 4, 20),
            zone = zone
        )

        assertEquals(1000.0, snap.totalExpense, 0.001)
        assertEquals(8000.0, snap.totalIncome, 0.001)
        assertNotNull(snap.overview)
        assertEquals(100.0, snap.overview!!.expenseMomPct ?: 0.0, 0.001)

        // 零食 40 / 1000 = 4% < 5% -> merged into 其他
        assertEquals(2, snap.expensePieSlices.size)
        assertTrue(snap.expensePieSlices.any { it.label == "其他" && it.isOther })

        // Frequent places strips timestamp
        assertEquals(1, snap.frequentPlaces.size)
        assertEquals("麦当劳", snap.frequentPlaces[0].name)
        assertEquals(2, snap.frequentPlaces[0].visits)

        // Overtime parsed & added to base salary
        assertNotNull(snap.overtime)
        assertEquals(3.0, snap.overtime!!.totalHours, 0.001)
        assertEquals(0.0, snap.overtime!!.weekdayHours, 0.001)
        assertEquals(3.0, snap.overtime!!.holidayHours, 0.001) // 2026-04-05 is Sunday
        assertEquals(5300.0, snap.overtime!!.estimatedMonthlySalary ?: 0.0, 0.001)
    }

    @Test
    fun `aggregate hides overtime when hideOvertime is true`() {
        val period = LocalDate.of(2026, 4, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 6), 20, 1, "加班", 200.0, note = "时长: 2.0 小时")
        )
        val snap = StatsAggregator.aggregate(
            mode = 1,
            periodDate = period,
            transactions = txs,
            prevTransactions = null,
            hideOvertime = true,
            monthlyBaseSalary = 5000f,
            today = LocalDate.of(2026, 4, 20),
            zone = zone
        )
        assertNull(snap.overtime)
    }

    @Test
    fun `role summaries total equals period expense and excludes ignored transactions`() {
        val period = LocalDate.of(2026, 4, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 2), 12, 0, "餐饮", 100.0).apply { payerLabel = "我" },
            tx(2, LocalDate.of(2026, 4, 3), 12, 0, "零食", 40.0).apply { payerLabel = "配偶" },
            tx(3, LocalDate.of(2026, 4, 4), 12, 0, "购物", 60.0),
            tx(4, LocalDate.of(2026, 4, 5), 12, 0, "餐饮", 50.0).apply {
                payerLabel = "我"
                excludeFromStats = true
            },
            tx(5, LocalDate.of(2026, 4, 6), 12, 0, "餐饮", 30.0).apply {
                payerLabel = "我"
                reimbursedAmount = 10.0
            },
            tx(6, LocalDate.of(2026, 4, 7), 12, 1, "工资", 8000.0).apply { payerLabel = "我" },
            tx(7, LocalDate.of(2026, 4, 8), 12, 2, "资产互转", 500.0).apply { payerLabel = "我" },
            tx(8, LocalDate.of(2026, 4, 9), 12, 0, "餐饮", 70.0).apply {
                payerLabel = "我"
                isSettled = false
            }
        )
        val snap = StatsAggregator.aggregate(
            mode = 1,
            periodDate = period,
            transactions = txs,
            prevTransactions = null,
            hideOvertime = false,
            monthlyBaseSalary = 0f,
            today = LocalDate.of(2026, 4, 20),
            zone = zone
        )
        assertEquals(220.0, snap.totalExpense, 0.001)
        assertEquals(snap.totalExpense, snap.roleSummaries.sumOf { it.amount }, 0.001)
        val me = snap.roleSummaries.first { it.key == "我" }
        assertEquals(120.0, me.amount, 0.001)
        assertEquals(2, me.count)
        val spouse = snap.roleSummaries.first { it.key == "配偶" }
        assertEquals(40.0, spouse.amount, 0.001)
        assertEquals(1, spouse.count)
        val unset = snap.roleSummaries.first { it.key == "" }
        assertEquals("未指定", unset.label)
        assertEquals(60.0, unset.amount, 0.001)
        assertEquals(1, unset.count)
    }

    @Test
    fun `prevTransactions matches current period filtering and net expense rules`() {
        val period = LocalDate.of(2027, 1, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2027, 1, 10), 12, 0, "数码", 300.0)
        )
        val prevTxs = listOf(
            tx(10, LocalDate.of(2026, 12, 10), 12, 0, "数码", 250.0).apply {
                reimbursedAmount = 50.0 // 净额 200.0
            },
            tx(11, LocalDate.of(2026, 12, 12), 12, 0, "数码", 999.0).apply {
                excludeFromStats = true
            },
            tx(12, LocalDate.of(2026, 12, 13), 12, 0, "餐饮", 888.0).apply {
                isSettled = false
            },
            tx(13, LocalDate.of(2026, 12, 14), 12, 0, "资产互转", 777.0)
        )
        val snap = StatsAggregator.aggregate(
            mode = 1,
            periodDate = period,
            transactions = txs,
            prevTransactions = prevTxs,
            hideOvertime = false,
            monthlyBaseSalary = 0f,
            today = LocalDate.of(2027, 1, 20),
            zone = zone
        )
        assertNotNull(snap.overview)
        // (300 - 200) / 200 * 100 = +50.0%
        assertEquals(50.0, snap.overview!!.expenseMomPct ?: 0.0, 0.001)
    }

    @Test
    fun `bill summary exposes counts and dimension rankings`() {
        val period = LocalDate.of(2026, 4, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 1), 9, 0, "餐饮", 100.0).apply {
                tags = "聚餐,朋友"
            },
            tx(2, LocalDate.of(2026, 4, 2), 13, 0, "餐饮", 60.0).apply { tags = "聚餐" },
            tx(3, LocalDate.of(2026, 4, 3), 18, 0, "交通", 40.0),
            tx(4, LocalDate.of(2026, 4, 4), 20, 1, "工资", 800.0)
        )
        val snap = StatsAggregator.aggregate(
            mode = 1,
            periodDate = period,
            transactions = txs,
            prevTransactions = emptyList(),
            hideOvertime = false,
            monthlyBaseSalary = 0f,
            today = LocalDate.of(2026, 4, 20),
            zone = zone
        )
        val summary = snap.billSummary
        assertNotNull(summary)
        assertEquals(4, summary!!.totalCount)
        assertEquals(3, summary.expenseCount)
        assertEquals(1, summary.incomeCount)
        assertEquals(200.0, summary.totalExpense, 0.001)
        assertEquals(800.0, summary.totalIncome, 0.001)
        assertEquals(600.0, summary.balance, 0.001)
        assertEquals(100.0, summary.largestExpense, 0.001)
        val titles = snap.dimensionGroups.map { it.title }
        assertTrue(titles.contains("支出分类"))
        assertTrue(titles.contains("场景标签"))
        assertTrue(titles.contains("消费星期"))
        val category = snap.dimensionGroups.first { it.title == "支出分类" }
        assertEquals("餐饮", category.items.first().label)
        assertEquals(160.0, category.items.first().amount, 0.001)
        assertEquals(80.0, category.items.first().percent, 0.1)
    }

    @Test
    fun `annual bills group by year and exclude stats-excluded and transfers`() {
        val txs = listOf(
            tx(1, LocalDate.of(2025, 3, 1), 10, 0, "餐饮", 100.0),
            tx(2, LocalDate.of(2025, 6, 1), 10, 1, "工资", 500.0),
            tx(3, LocalDate.of(2026, 1, 1), 10, 0, "餐饮", 80.0),
            tx(4, LocalDate.of(2026, 2, 1), 10, 0, "数码", 999.0).apply { excludeFromStats = true },
            tx(5, LocalDate.of(2026, 2, 2), 10, 2, "资产互转", 700.0)
        )
        val years = StatsAggregator.aggregateAnnualBills(txs, zone)
        assertEquals(2, years.size)
        assertEquals(2026, years[0].year)
        assertEquals(80.0, years[0].expense, 0.001)
        assertEquals(1, years[0].count)
        assertEquals(2025, years[1].year)
        assertEquals(100.0, years[1].expense, 0.001)
        assertEquals(500.0, years[1].income, 0.001)
        assertEquals(400.0, years[1].balance, 0.001)
        assertEquals(2, years[1].count)
    }
}
