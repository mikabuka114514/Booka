package com.example.budgetapp.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.Random

/**
 * OPT-P1-3 规则匹配缓存、共享 fullText、时间解析去异常与 ReDoS 保护的等价性/安全测试。
 */
class A11yRuleEngineOptTest {

    private val legacyTimePatterns = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy/MM/dd HH:mm:ss",
        "yyyy/MM/dd HH:mm",
        "yyyy年M月d日 HH:mm:ss",
        "yyyy年M月d日 HH:mm",
        "MM-dd HH:mm:ss",
        "MM-dd HH:mm",
        "M月d日 HH:mm"
    )

    /** 优化前 parseTimeMillis 原样参考实现（每次新建 SimpleDateFormat 并 try/catch 抛异常）。 */
    private fun legacyParseTimeMillis(raw: String): Long? {
        if (raw.isBlank()) return null
        val clean = raw.trim()
        val curYear = Calendar.getInstance().get(Calendar.YEAR)
        for (p in legacyTimePatterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.CHINA).apply { isLenient = false }
                val d = sdf.parse(clean) ?: continue
                val cal = Calendar.getInstance().apply { time = d }
                if (!p.contains("yyyy")) {
                    cal.set(Calendar.YEAR, curYear)
                }
                return cal.timeInMillis
            } catch (_: Throwable) {
            }
        }
        return null
    }

    @Test
    fun parseTimeMillisMatchesLegacyExactlyAcrossFormatsAndAlternatingReuse() {
        val samples = listOf(
            "2026-12-26 15:30:45", "2026-12-26 15:30", "2026/12/26 08:05:09", "2026/12/26 08:05",
            "2026年12月26日 15:30:05", "2026年12月26日 15:30", "12-26 09:15:30", "12-26 09:15",
            "12月26日 09:15", "2024-02-29 12:00", "2026-02-29 12:00", "2026-13-01 00:00",
            "2026-12-26 25:00", "2026-12-26 15:30:00 trailing", "2026-12-26", "15:30",
            "", "   ", "支付成功时间 15:30", "订单 20261226 1530", "2026-1-5 8:05",
            "01-05 08:05", "1月5日 8:05", "2026/02/29 10:00", "2024年2月29日 08:00"
        )
        // 交替运行多次，覆盖 ThreadLocal SimpleDateFormat 在不同格式间复用的状态污染风险
        repeat(20) {
            for (s in samples.shuffled(Random(it * 31L + 7))) {
                val expected = legacyParseTimeMillis(s)
                val actual = A11yRuleEngine.parseTimeMillis(s)
                assertEquals("time parse mismatch for <$s>", expected, actual)
            }
        }
    }

    @Test
    fun hasTwoDecimalPlacesMatchesRegexOnAmountAlphabet() {
        val rnd = Random(42L)
        val alphabet = charArrayOf('0', '1', '2', '9', '.', ',', '+', '-', '¥', '$')
        repeat(3000) {
            val len = rnd.nextInt(14)
            val sb = StringBuilder()
            repeat(len) { sb.append(alphabet[rnd.nextInt(alphabet.size)]) }
            val s = sb.toString()
            val legacy = s.matches(Regex(""".*\.[0-9]{2}$"""))
            assertEquals("decimal check mismatch for <$s>", legacy, A11yRuleEngine.hasTwoDecimalPlaces(s))
        }
    }

    private fun computeSpecificityRef(rule: A11yRule): Int {
        var score = 0
        if (rule.activityContains.isNotBlank()) score += 30
        score += rule.mustContainTexts.size * 20
        score += rule.mustNotContainTexts.size * 5
        score += when (rule.amountSelector.mode) {
            FieldSelector.MODE_VIEW_ID -> 25
            FieldSelector.MODE_ANCHOR_NEXT -> 20
            FieldSelector.MODE_INDEX -> 15
            else -> 0
        }
        if (rule.remarkSelector.isConfigured()) score += 5
        if (rule.assetSelector.isConfigured()) score += 5
        if (rule.timeSelector.isConfigured()) score += 5
        return score
    }

    /** 原 matchAndExtract 无缓存、逐条 testSingleRule 的参考实现。 */
    private fun legacyMatchAndExtract(
        snapshot: A11yNodeSnapshot,
        rules: List<A11yRule>,
        isInCooldown: ((A11yRule, Double) -> Boolean)? = null
    ): A11yRuleEngine.MatchResult? {
        if (snapshot.truncated || snapshot.nodes.isEmpty() || rules.isEmpty()) return null
        val sorted = rules
            .filter { it.enabled && it.packageName.isNotBlank() }
            .sortedWith(
                compareByDescending<A11yRule> { it.priority }
                    .thenByDescending { computeSpecificityRef(it) }
            )
        for (rule in sorted) {
            val test = A11yRuleEngine.testSingleRule(snapshot, rule)
            val res = test.result
            if (test.matched && res != null) {
                if (isInCooldown != null && isInCooldown(rule, res.amount)) continue
                return res
            }
        }
        return null
    }

    @Test
    fun matchAndExtractWithCachesMatchesLegacyAcrossRandomSnapshotsAndRuleOrders() {
        val rnd = Random(20261226L)
        val modes = listOf(
            FieldSelector.MODE_REGEX, FieldSelector.MODE_SMART_AMOUNT,
            FieldSelector.MODE_INDEX, FieldSelector.MODE_VIEW_ID
        )

        for (iter in 0 until 300) {
            val pkg = if (rnd.nextBoolean()) "com.tencent.mm" else "com.eg.android.AlipayGphone"
            val nodes = listOf(
                CapturedNode(0, 0, "com.x:id/amt", "支付成功", "", "TextView"),
                CapturedNode(1, 1, "", "¥" + (1 + rnd.nextInt(200)) + "." + listOf("00", "50", "25")[rnd.nextInt(3)], "", "TextView", 0, 0, 100, 40),
                CapturedNode(2, 1, "", "2026-12-26 15:30", "", "TextView"),
                CapturedNode(3, 1, "", "瑞幸咖啡", "", "TextView"),
                CapturedNode(4, 1, "", "零钱", "", "TextView")
            )
            val snapshot = A11yNodeSnapshot(
                timestamp = 1_800_000_000_000L,
                packageName = pkg,
                appName = "测试",
                activityName = "PayActivity",
                nodes = nodes,
                truncated = false
            )
            val rules = ArrayList<A11yRule>()
            for (i in 0 until 12) {
                val rulePkg = if (rnd.nextInt(10) < 7) pkg else "com.other.app"
                val mode = modes[rnd.nextInt(modes.size)]
                val selectorValue = when (mode) {
                    FieldSelector.MODE_REGEX -> listOf("""[¥￥]\s*([0-9]+\.[0-9]{2})""", """(\d+\.\d+)""", """\[unclosed""")[rnd.nextInt(3)]
                    FieldSelector.MODE_INDEX -> listOf("1", "2", "3", "0")[rnd.nextInt(4)]
                    FieldSelector.MODE_VIEW_ID -> "amt"
                    else -> ""
                }
                rules.add(
                    A11yRule(
                        id = "rule-$i",
                        enabled = rnd.nextInt(10) < 8,
                        priority = rnd.nextInt(5) - 2,
                        packageName = rulePkg,
                        mustContainTexts = if (rnd.nextBoolean()) listOf("支付成功") else emptyList(),
                        mustNotContainTexts = if (rnd.nextInt(5) == 0) listOf("不存在词") else emptyList(),
                        amountSelector = FieldSelector(mode = mode, value = selectorValue),
                        timeSelector = if (rnd.nextBoolean()) FieldSelector(FieldSelector.MODE_INDEX, "2") else FieldSelector(),
                        fixedCategory = "分类$i"
                    )
                )
            }
            // 乱序多次重复匹配，覆盖排序 LRU 命中与未命中两种路径
            repeat(5) { rep ->
                val shuffled = rules.shuffled(Random(iter * 100L + rep))
                val expected = legacyMatchAndExtract(snapshot, shuffled) { _, amount -> amount > 50.0 }
                val actual = A11yRuleEngine.matchAndExtract(snapshot, shuffled) { _, amount -> amount > 50.0 }
                assertEquals(expected, actual)
            }
        }
    }

    @Test
    fun catastrophicRuleRegexIsBudgetedAndFallsThroughToNextRule() {
        val longA = StringBuilder()
        repeat(6000) { longA.append('a') }
        longA.append('!')
        val snapshot = A11yNodeSnapshot(
            timestamp = 1_800_000_000_000L,
            packageName = "com.example.test",
            appName = "测试",
            activityName = "",
            nodes = listOf(
                CapturedNode(0, 0, "", "文本 $longA", "", "TextView"),
                CapturedNode(1, 0, "", "实付 ¥28.50", "", "TextView")
            )
        )
        val evilRule = A11yRule(
            id = "evil",
            priority = 100,
            packageName = "com.example.test",
            amountSelector = FieldSelector(mode = FieldSelector.MODE_REGEX, value = "(a+)+$")
        )
        val normalRule = A11yRule(
            id = "normal",
            priority = 10,
            packageName = "com.example.test",
            amountSelector = FieldSelector(mode = FieldSelector.MODE_REGEX, value = """¥\s*([0-9]+\.[0-9]{2})""")
        )

        val start = System.nanoTime()
        val result = A11yRuleEngine.matchAndExtract(snapshot, listOf(evilRule, normalRule))
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L

        assertNotNull("异常回溯正则超时判不匹配后必须继续后续正常规则", result)
        assertEquals("normal", result!!.rule.id)
        assertEquals(28.50, result.amount, 0.0001)
        assertTrue("恶意正则处理耗时应受预算约束，实际 ${elapsedMs}ms", elapsedMs < 2_000L)
    }

    @Test
    fun packageMismatchTestSingleRuleKeepsLegacyReasonWhileMatchAndExtractSkipsCleanly() {
        val snapshot = A11yNodeSnapshot(
            packageName = "com.a",
            nodes = listOf(CapturedNode(0, 0, "", "¥10.00", "", "TextView"))
        )
        val rule = A11yRule(packageName = "com.b")
        val direct = A11yRuleEngine.testSingleRule(snapshot, rule)
        assertEquals(false, direct.matched)
        assertTrue(direct.reason.contains("包名不匹配"))
        assertNull(A11yRuleEngine.matchAndExtract(snapshot, listOf(rule)))
    }

    @Test
    fun signedAutoTypeRulePreservesPlusSignAsIncome() {
        val snapshot = A11yNodeSnapshot(
            packageName = "com.tencent.mm",
            nodes = listOf(
                CapturedNode(0, 0, "", "账单详情", "", "TextView"),
                CapturedNode(1, 0, "", "+100.00", "", "TextView")
            )
        )
        val rule = A11yRule(
            id = "auto_signed",
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("账单详情"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            incomeKeywords = emptyList(),
            amountSelector = FieldSelector(
                FieldSelector.MODE_REGEX,
                "(?<![0-9.,])([-−+＋]?\\s*[¥￥]?\\s*(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)\\.[0-9]{2})(?![0-9.]|,[0-9])"
            )
        )
        val result = A11yRuleEngine.matchAndExtract(snapshot, listOf(rule))
        assertNotNull(result)
        assertEquals(1, result!!.txType)
        assertEquals(100.0, result.amount, 0.0001)
    }
}
